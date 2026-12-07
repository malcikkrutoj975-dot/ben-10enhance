package com.ben10mod.morph;

import com.ben10mod.Ben10Mod;
import com.ben10mod.alien.Alien;
import com.ben10mod.entity.AlienEntity;
import com.ben10mod.fx.Fx;
import com.ben10mod.network.StatusPayload;
import com.ben10mod.registry.ModEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Server-side brain of the mod: transformation, timers, passive bonuses and the 12 special abilities.
 * All balance numbers are at the top of each ability, tweak them freely.
 */
public final class MorphManager {
    /** How long an alien form lasts (ticks). 20 ticks = 1 second. */
    public static final int MORPH_DURATION = 20 * 60 * 3;
    public static final int RECHARGE_TIMEOUT = 20 * 30;
    public static final int RECHARGE_MANUAL = 20 * 3;
    public static final int TIME_STOP_TICKS = 20 * 8;
    /** Ability damage against other players is multiplied by this (so PvP is not one-shot). */
    public static final float PVP_FACTOR = 0.35f;

    private static final Identifier MODIFIER_ID = Ben10Mod.id("omnitrix_morph");

    private static final Map<UUID, MorphState> STATES = new HashMap<>();
    private static final Map<UUID, Long> RECHARGE_UNTIL = new HashMap<>();
    private static final List<Task> TASKS = new ArrayList<>();

    private static final List<RegistryEntry<EntityAttribute>> TOUCHED = List.of(
            EntityAttributes.GENERIC_SCALE,
            EntityAttributes.GENERIC_MOVEMENT_SPEED,
            EntityAttributes.GENERIC_MAX_HEALTH,
            EntityAttributes.GENERIC_ARMOR,
            EntityAttributes.GENERIC_ARMOR_TOUGHNESS,
            EntityAttributes.GENERIC_ATTACK_DAMAGE,
            EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE,
            EntityAttributes.GENERIC_STEP_HEIGHT,
            EntityAttributes.GENERIC_JUMP_STRENGTH,
            EntityAttributes.GENERIC_SAFE_FALL_DISTANCE,
            EntityAttributes.PLAYER_BLOCK_INTERACTION_RANGE);

    private static final List<RegistryEntry<StatusEffect>> PASSIVE_EFFECTS = List.of(
            StatusEffects.FIRE_RESISTANCE,
            StatusEffects.STRENGTH,
            StatusEffects.RESISTANCE,
            StatusEffects.SPEED,
            StatusEffects.HASTE,
            StatusEffects.ABSORPTION);

    private enum Reason { MANUAL, TIMEOUT, SILENT }

    private static final class Task {
        int ticks;
        final UUID owner;
        final Consumer<ServerPlayerEntity> action;

        Task(int ticks, UUID owner, Consumer<ServerPlayerEntity> action) {
            this.ticks = ticks;
            this.owner = owner;
            this.action = action;
        }
    }

    private MorphManager() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(MorphManager::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> silentClear(handler.getPlayer()));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) {
                silentClear(player);
            }
        });
        // Time Stop: damage dealt by the XLR8 player to frozen enemies is stored and released later.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (STATES.isEmpty() || source.getAttacker() == null) {
                return true;
            }
            MorphState state = STATES.get(source.getAttacker().getUuid());
            if (state != null && state.timeStopTicks > 0 && state.frozen.contains(entity.getUuid())) {
                state.storedDamage.merge(entity.getUuid(), amount, Float::sum);
                if (entity.getWorld() instanceof ServerWorld world) {
                    Vec3d c = entity.getBoundingBox().getCenter();
                    world.spawnParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 6, 0.3, 0.4, 0.3, 0.2);
                    Fx.dustAt(world, c, new float[]{0.85f, 0.85f, 0.95f}, 1.4f);
                }
                return false;
            }
            return true;
        });
    }

    // ------------------------------------------------------------------ queries

    public static boolean isMorphed(ServerPlayerEntity player) {
        return STATES.containsKey(player.getUuid());
    }

    /** Used by AlienEntity (server side) to know whether it should still exist. */
    public static boolean isMorphedInto(PlayerEntity player, Alien alien) {
        MorphState state = STATES.get(player.getUuid());
        return state != null && state.alien == alien;
    }

    // ------------------------------------------------------------------ transform / revert

    public static void transform(ServerPlayerEntity player, Alien alien) {
        if (alien == null || player.isSpectator()) {
            return;
        }
        if (!OmnitrixData.isWorn(player)) {
            player.sendMessage(Text.translatable("message.ben10.no_omnitrix"), true);
            return;
        }

        MorphState current = STATES.get(player.getUuid());
        if (current != null && current.alien == alien) {
            revert(player);
            return;
        }

        long now = player.server.getTicks();
        if (current == null) {
            Long until = RECHARGE_UNTIL.get(player.getUuid());
            if (until != null && now < until) {
                long seconds = (until - now + 19) / 20;
                player.sendMessage(Text.translatable("message.ben10.recharging", seconds), true);
                return;
            }
        } else {
            cleanup(player, current);
            STATES.remove(player.getUuid());
        }

        MorphState state = new MorphState(alien, MORPH_DURATION);
        STATES.put(player.getUuid(), state);
        applyAttributes(player, alien);
        applyEffects(player, alien);
        spawnAlienEntity(player, state);

        ServerWorld world = player.getServerWorld();
        Vec3d center = player.getPos().add(0, player.getHeight() * 0.5, 0);
        float[] color = alien.color();
        Fx.lightningBurst(world, center, color, 14, 3.2);
        Fx.ring(world, player.getPos().add(0, 0.1, 0), 1.5, color, 40, 1.4f);
        Fx.ring(world, player.getPos().add(0, 0.1, 0), 2.6, color, 60, 1.2f);
        world.spawnParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 50, 0.7, 1.0, 0.7, 0.4);
        Fx.broadcast(world, center, "flash", 0xFFFFFF, 40);
        Fx.broadcast(world, center, "shake_m", 0, 30);
        sound(world, player, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.2f, 1.4f);
        sound(world, player, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.6f);
        player.sendMessage(Text.translatable("message.ben10.transformed", alien.displayName()), true);
        sendStatus(player, state);
    }

    public static void revert(ServerPlayerEntity player) {
        MorphState state = STATES.remove(player.getUuid());
        if (state == null) {
            return;
        }
        finish(player, state, Reason.MANUAL);
    }

    private static void silentClear(ServerPlayerEntity player) {
        MorphState state = STATES.remove(player.getUuid());
        if (state != null) {
            finish(player, state, Reason.SILENT);
        }
    }

    private static void finish(ServerPlayerEntity player, MorphState state, Reason reason) {
        cleanup(player, state);
        if (reason == Reason.SILENT) {
            return;
        }
        long recharge = reason == Reason.TIMEOUT ? RECHARGE_TIMEOUT : RECHARGE_MANUAL;
        RECHARGE_UNTIL.put(player.getUuid(), (long) player.server.getTicks() + recharge);

        ServerWorld world = player.getServerWorld();
        Vec3d center = player.getPos().add(0, player.getHeight() * 0.5, 0);
        Fx.lightningBurst(world, center, state.alien.color(), 8, 2.4);
        world.spawnParticles(ParticleTypes.CLOUD, player.getX(), player.getBodyY(0.5), player.getZ(),
                25, 0.4, 0.7, 0.4, 0.05);
        Fx.broadcast(world, center, "flash", 0xFFFFFF, 30);
        sound(world, player, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.2f);
        player.sendMessage(Text.translatable(reason == Reason.TIMEOUT
                ? "message.ben10.timeout" : "message.ben10.reverted"), true);
        ServerPlayNetworking.send(player, new StatusPayload("", 0, 0, 0, 0));
    }

    /** Removes bonuses, the 3D shell and any running Time Stop. */
    private static void cleanup(ServerPlayerEntity player, MorphState state) {
        if (state.timeStopTicks > 0) {
            endTimeStop(player, state, false);
        }
        clearAttributes(player);
        for (RegistryEntry<StatusEffect> effect : PASSIVE_EFFECTS) {
            player.removeStatusEffect(effect);
        }
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
        discardEntity(player.server, state);
    }

    // ------------------------------------------------------------------ ticking

    private static void tick(MinecraftServer server) {
        if (STATES.isEmpty()) {
            TASKS.clear();
            return;
        }

        // scheduled tasks
        if (!TASKS.isEmpty()) {
            List<Task> due = new ArrayList<>();
            Iterator<Task> taskIt = TASKS.iterator();
            while (taskIt.hasNext()) {
                Task task = taskIt.next();
                if (--task.ticks < 0) {
                    taskIt.remove();
                    due.add(task);
                }
            }
            for (Task task : due) {
                ServerPlayerEntity owner = server.getPlayerManager().getPlayer(task.owner);
                if (owner != null && STATES.containsKey(task.owner)) {
                    task.action.accept(owner);
                }
            }
        }

        Iterator<Map.Entry<UUID, MorphState>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, MorphState> entry = it.next();
            MorphState state = entry.getValue();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());

            if (player == null || player.isRemoved() || player.isDead() || player.isSpectator()) {
                if (player != null) {
                    cleanup(player, state);
                } else {
                    releaseFrozen(server, state);
                    discardEntity(server, state);
                }
                it.remove();
                continue;
            }

            state.ticksLeft--;
            for (int i = 0; i < state.cooldowns.length; i++) {
                if (state.cooldowns[i] > 0) {
                    state.cooldowns[i]--;
                }
            }

            if (state.ticksLeft <= 0) {
                it.remove();
                finish(player, state, Reason.TIMEOUT);
                continue;
            }

            ensureAlienEntity(player, state);
            tickLeap(player, state);
            if (state.timeStopTicks > 0) {
                tickTimeStop(player, state);
            }

            if (state.ticksLeft % 3 == 0) {
                aura(player, state.alien);
            }
            if (state.ticksLeft % 4 == 0) {
                sendStatus(player, state);
            }
            if (state.ticksLeft % 20 == 0) {
                applyEffects(player, state.alien);
                int seconds = state.ticksLeft / 20;
                player.sendMessage(Text.translatable("message.ben10.time_left", state.alien.displayName(),
                        seconds / 60, String.format("%02d", seconds % 60)), true);
            }
        }
    }

    private static void sendStatus(ServerPlayerEntity player, MorphState state) {
        ServerPlayNetworking.send(player, new StatusPayload(state.alien.id(), state.ticksLeft,
                state.cooldowns[0], state.cooldowns[1], state.cooldowns[2]));
    }

    /** Passive glowing aura around the transformed player. */
    private static void aura(ServerPlayerEntity player, Alien alien) {
        ServerWorld world = player.getServerWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Vec3d base = player.getPos();
        double h = player.getHeight();
        Vec3d p = base.add((r.nextDouble() - 0.5) * 0.9, r.nextDouble() * h, (r.nextDouble() - 0.5) * 0.9);
        float[] c = alien.color();
        switch (alien) {
            case HEATBLAST -> {
                world.spawnParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 2, 0.1, 0.1, 0.1, 0.01);
                if (r.nextInt(4) == 0) {
                    world.spawnParticles(ParticleTypes.LAVA, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                }
            }
            case FOUR_ARMS -> {
                Fx.dustAt(world, p, c, 1.2f);
                if (r.nextInt(6) == 0) {
                    Fx.arc(world, p, p.add((r.nextDouble() - 0.5) * 1.4, (r.nextDouble() - 0.5), (r.nextDouble() - 0.5) * 1.4), c, 0.3);
                }
            }
            case XLR8 -> {
                if (r.nextInt(3) == 0) {
                    Fx.arc(world, p, p.add((r.nextDouble() - 0.5) * 1.6, (r.nextDouble() - 0.5) * 1.2,
                            (r.nextDouble() - 0.5) * 1.6), c, 0.35);
                }
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0.1, 0.1, 0.1, 0.05);
            }
            case DIAMONDHEAD -> {
                world.spawnParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.01);
                Fx.dustAt(world, p, c, 1.0f);
            }
        }
    }

    private static void ensureAlienEntity(ServerPlayerEntity player, MorphState state) {
        if (state.entityUuid != null) {
            Entity existing = player.getServerWorld().getEntity(state.entityUuid);
            if (existing instanceof AlienEntity && !existing.isRemoved()) {
                return;
            }
        }
        spawnAlienEntity(player, state);
    }

    private static void spawnAlienEntity(ServerPlayerEntity player, MorphState state) {
        ServerWorld world = player.getServerWorld();
        AlienEntity shell = new AlienEntity(ModEntities.ALIEN, world);
        shell.setOwnerUuid(player.getUuid());
        shell.setAlien(state.alien);
        shell.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
        shell.setCustomName(player.getDisplayName());
        shell.setCustomNameVisible(true);
        world.spawnEntity(shell);
        state.entityUuid = shell.getUuid();
    }

    private static void discardEntity(MinecraftServer server, MorphState state) {
        if (state.entityUuid == null) {
            return;
        }
        for (ServerWorld world : server.getWorlds()) {
            Entity entity = world.getEntity(state.entityUuid);
            if (entity != null) {
                entity.discard();
            }
        }
        state.entityUuid = null;
    }

    // ------------------------------------------------------------------ passives

    private static void clearAttributes(ServerPlayerEntity player) {
        for (RegistryEntry<EntityAttribute> attribute : TOUCHED) {
            EntityAttributeInstance instance = player.getAttributeInstance(attribute);
            if (instance != null) {
                instance.removeModifier(MODIFIER_ID);
            }
        }
    }

    private static void modify(ServerPlayerEntity player, RegistryEntry<EntityAttribute> attribute,
                               double value, EntityAttributeModifier.Operation operation) {
        EntityAttributeInstance instance = player.getAttributeInstance(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(MODIFIER_ID);
        instance.addTemporaryModifier(new EntityAttributeModifier(MODIFIER_ID, value, operation));
    }

    private static void applyAttributes(ServerPlayerEntity player, Alien alien) {
        clearAttributes(player);
        EntityAttributeModifier.Operation add = EntityAttributeModifier.Operation.ADD_VALUE;
        EntityAttributeModifier.Operation mul = EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE;

        if (alien.scale() != 1.0f) {
            modify(player, EntityAttributes.GENERIC_SCALE, alien.scale() - 1.0, mul);
        }

        switch (alien) {
            case HEATBLAST -> {
                modify(player, EntityAttributes.GENERIC_SAFE_FALL_DISTANCE, 3.0, add);
                modify(player, EntityAttributes.GENERIC_ATTACK_DAMAGE, 5.0, add);
            }
            case FOUR_ARMS -> {
                modify(player, EntityAttributes.GENERIC_MAX_HEALTH, 20.0, add);
                modify(player, EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.8, add);
                modify(player, EntityAttributes.GENERIC_ATTACK_DAMAGE, 14.0, add);
                modify(player, EntityAttributes.PLAYER_BLOCK_INTERACTION_RANGE, 1.5, add);
                modify(player, EntityAttributes.GENERIC_STEP_HEIGHT, 0.4, add);
            }
            case XLR8 -> {
                modify(player, EntityAttributes.GENERIC_MOVEMENT_SPEED, 1.5, mul);
                modify(player, EntityAttributes.GENERIC_JUMP_STRENGTH, 0.3, mul);
                modify(player, EntityAttributes.GENERIC_STEP_HEIGHT, 0.4, add);
                modify(player, EntityAttributes.GENERIC_SAFE_FALL_DISTANCE, 8.0, add);
                modify(player, EntityAttributes.GENERIC_ATTACK_DAMAGE, 7.0, add);
            }
            case DIAMONDHEAD -> {
                modify(player, EntityAttributes.GENERIC_ARMOR, 12.0, add);
                modify(player, EntityAttributes.GENERIC_ARMOR_TOUGHNESS, 6.0, add);
                modify(player, EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.5, add);
                modify(player, EntityAttributes.GENERIC_ATTACK_DAMAGE, 9.0, add);
                modify(player, EntityAttributes.GENERIC_MOVEMENT_SPEED, -0.1, mul);
            }
        }
        if (alien == Alien.FOUR_ARMS) {
            player.setHealth(Math.min(player.getMaxHealth(), player.getHealth() + 20.0f));
        }
    }

    private static void applyEffects(ServerPlayerEntity player, Alien alien) {
        switch (alien) {
            case HEATBLAST -> player.addStatusEffect(effect(StatusEffects.FIRE_RESISTANCE, 0));
            case FOUR_ARMS -> {
                player.addStatusEffect(effect(StatusEffects.STRENGTH, 1));
                player.addStatusEffect(effect(StatusEffects.RESISTANCE, 1));
            }
            case DIAMONDHEAD -> player.addStatusEffect(effect(StatusEffects.RESISTANCE, 1));
            default -> {
            }
        }
    }

    private static StatusEffectInstance effect(RegistryEntry<StatusEffect> type, int amplifier) {
        // Short duration, refreshed every second: nothing persists if the server stops.
        return new StatusEffectInstance(type, 60, amplifier, true, false, false);
    }

    // ------------------------------------------------------------------ ability framework

    public static void useAbility(ServerPlayerEntity player, int slot) {
        if (slot < 0 || slot >= Alien.ABILITY_COUNT) {
            return;
        }
        MorphState state = STATES.get(player.getUuid());
        if (state == null) {
            player.sendMessage(Text.translatable("message.ben10.not_transformed"), true);
            return;
        }
        if (state.cooldowns[slot] > 0) {
            player.sendMessage(Text.translatable("message.ben10.ability_cooldown",
                    (state.cooldowns[slot] + 19) / 20), true);
            return;
        }

        String animation = switch (state.alien) {
            case HEATBLAST -> switch (slot) {
                case 0 -> fireBeam(player);
                case 1 -> infernoNova(player);
                default -> blazeRocket(player);
            };
            case FOUR_ARMS -> switch (slot) {
                case 0 -> seismicSlam(player);
                case 1 -> quadPunch(player, state);
                default -> titanLeap(player, state);
            };
            case XLR8 -> switch (slot) {
                case 0 -> sonicDash(player);
                case 1 -> timeStop(player, state);
                default -> whirlwindBlitz(player);
            };
            case DIAMONDHEAD -> switch (slot) {
                case 0 -> crystalBarrage(player);
                case 1 -> diamondArmor(player);
                default -> spikeEruption(player);
            };
        };

        if (animation == null) {
            return;
        }
        state.cooldowns[slot] = state.alien.cooldown(slot);
        triggerAnim(player, state, animation);
        sendStatus(player, state);
    }

    private static void triggerAnim(ServerPlayerEntity player, MorphState state, String name) {
        if (state.entityUuid == null) {
            return;
        }
        Entity shell = player.getServerWorld().getEntity(state.entityUuid);
        if (shell instanceof AlienEntity alienEntity) {
            alienEntity.triggerAnim("action", name);
        }
    }

    private static void schedule(ServerPlayerEntity player, int delay, Consumer<ServerPlayerEntity> action) {
        TASKS.add(new Task(Math.max(0, delay), player.getUuid(), action));
    }

    // ------------------------------------------------------------------ damage helpers

    /** Deals ability damage, ignoring the "recently hurt" immunity. Returns true if the hit landed. */
    private static boolean hit(ServerPlayerEntity source, LivingEntity target, float amount,
                               double knockback, double lift, int fireSeconds) {
        ServerWorld world = source.getServerWorld();
        float dmg = target instanceof PlayerEntity ? amount * PVP_FACTOR : amount;
        target.timeUntilRegen = 0;
        boolean landed = target.damage(world.getDamageSources().playerAttack(source), dmg);
        if (landed) {
            if (fireSeconds > 0) {
                target.setOnFireFor(fireSeconds);
            }
            if (knockback > 0) {
                target.takeKnockback(knockback, source.getX() - target.getX(), source.getZ() - target.getZ());
            }
            if (lift > 0) {
                target.addVelocity(0, lift, 0);
                target.velocityModified = true;
            }
        }
        return landed;
    }

    private static List<LivingEntity> living(ServerPlayerEntity player, Box box) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : player.getServerWorld().getOtherEntities(player, box)) {
            if (e instanceof LivingEntity living && living.isAlive() && !(e instanceof AlienEntity)
                    && !(e instanceof PlayerEntity pl && pl.isSpectator())) {
                out.add(living);
            }
        }
        return out;
    }

    private static List<LivingEntity> around(ServerPlayerEntity player, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : living(player, player.getBoundingBox().expand(radius, radius * 0.5, radius))) {
            if (e.squaredDistanceTo(player) <= radius * radius) {
                out.add(e);
            }
        }
        return out;
    }

    private static List<LivingEntity> alongRay(ServerPlayerEntity player, Vec3d from, Vec3d dir,
                                               double range, double radius) {
        Box box = new Box(from, from.add(dir.multiply(range))).expand(radius + 2);
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : living(player, box)) {
            Vec3d c = e.getBoundingBox().getCenter();
            double t = Math.max(0, Math.min(range, c.subtract(from).dotProduct(dir)));
            Vec3d closest = from.add(dir.multiply(t));
            if (closest.distanceTo(c) <= radius + e.getWidth() * 0.5) {
                out.add(e);
            }
        }
        return out;
    }

    private static void launch(ServerPlayerEntity player, double x, double y, double z) {
        player.setVelocity(x, y, z);
        player.fallDistance = 0.0f;
        player.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(player));
    }

    private static void sound(ServerWorld world, ServerPlayerEntity player, SoundEvent sound, float volume, float pitch) {
        world.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundCategory.PLAYERS, volume, pitch);
    }

    // ================================================================== HEATBLAST

    /** Z: a flamethrower beam, 4 pulses. */
    private static String fireBeam(ServerPlayerEntity player) {
        fireBeamPulse(player, 4);
        return "ability";
    }

    private static void fireBeamPulse(ServerPlayerEntity player, int remaining) {
        ServerWorld world = player.getServerWorld();
        Vec3d eye = player.getEyePos();
        Vec3d dir = player.getRotationVec(1.0f).normalize();
        float[] orange = Alien.HEATBLAST.color();
        for (double d = 0.8; d <= 24; d += 0.5) {
            Vec3d p = eye.add(dir.multiply(d)).subtract(0, 0.25, 0);
            double spread = 0.08 + d * 0.012;
            world.spawnParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 2, spread, spread, spread, 0.01);
            Fx.dustAt(world, p, orange, 1.8f);
            if (((int) (d * 2)) % 6 == 0) {
                world.spawnParticles(ParticleTypes.LAVA, p.x, p.y, p.z, 1, 0.1, 0.1, 0.1, 0);
            }
        }
        for (LivingEntity target : alongRay(player, eye, dir, 24, 1.1)) {
            hit(player, target, 14.0f, 0.5, 0.15, 8);
            Vec3d c = target.getBoundingBox().getCenter();
            world.spawnParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        }
        Fx.broadcast(world, player.getPos(), "shake_s", 0, 24);
        sound(world, player, SoundEvents.ITEM_FIRECHARGE_USE, 1.0f, 0.7f);
        if (remaining > 1) {
            schedule(player, 5, p -> fireBeamPulse(p, remaining - 1));
        }
    }

    /** C: charges for a moment, then a huge fire explosion around you. */
    private static String infernoNova(ServerPlayerEntity player) {
        float[] orange = Alien.HEATBLAST.color();
        for (int i = 0; i < 10; i++) {
            final int step = i;
            schedule(player, i, p -> {
                ServerWorld w = p.getServerWorld();
                Fx.ring(w, p.getPos().add(0, 0.2 + step * 0.15, 0), 3.0 - step * 0.28, orange, 24, 1.3f);
                w.spawnParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 1, p.getZ(), 6, 0.4, 0.6, 0.4, 0.05);
                sound(w, p, SoundEvents.BLOCK_FIRE_AMBIENT, 1.0f, 1.0f + step * 0.08f);
            });
        }
        schedule(player, 10, p -> {
            ServerWorld w = p.getServerWorld();
            Vec3d c = p.getPos().add(0, 1, 0);
            for (LivingEntity t : around(p, 8)) {
                hit(p, t, 40.0f, 2.2, 0.7, 10);
            }
            for (int r = 1; r <= 8; r++) {
                final int rr = r;
                schedule(p, r / 2, q -> {
                    ServerWorld qw = q.getServerWorld();
                    Fx.ring(qw, q.getPos().add(0, 0.2, 0), rr, orange, 12 + rr * 6, 1.6f);
                    qw.spawnParticles(ParticleTypes.FLAME, q.getX(), q.getY() + 0.3, q.getZ(), 14 + rr * 3,
                            rr * 0.6, 0.2, rr * 0.6, 0.06);
                });
            }
            w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
            w.spawnParticles(ParticleTypes.LAVA, c.x, c.y, c.z, 30, 3, 1, 3, 0);
            Fx.lightningBurst(w, c, orange, 12, 6);
            Fx.broadcast(w, c, "flash", 0xFF8A1F, 40);
            Fx.broadcast(w, c, "veins", Alien.HEATBLAST.colorInt(), 40);
            Fx.broadcast(w, c, "shake_l", 0, 40);
            sound(w, p, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.4f, 0.6f);
            sound(w, p, SoundEvents.ITEM_FIRECHARGE_USE, 1.5f, 0.5f);
        });
        return "slam";
    }

    /** B: a rocket launch with a burning trail that hurts everyone who is close. */
    private static String blazeRocket(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        Vec3d look = player.getRotationVec(1.0f);
        launch(player, look.x * 1.1, 1.5 + Math.max(0, look.y) * 0.8, look.z * 1.1);
        for (LivingEntity t : around(player, 4)) {
            hit(player, t, 25.0f, 1.6, 0.6, 8);
        }
        float[] orange = Alien.HEATBLAST.color();
        Fx.ring(world, player.getPos().add(0, 0.1, 0), 2, orange, 40, 1.6f);
        world.spawnParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY(), player.getZ(), 3, 0.8, 0.1, 0.8, 0);
        Fx.broadcast(world, player.getPos(), "shake_m", 0, 30);
        sound(world, player, SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.4f, 0.7f);
        for (int i = 1; i <= 24; i++) {
            schedule(player, i, p -> {
                ServerWorld w = p.getServerWorld();
                p.fallDistance = 0.0f;
                w.spawnParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.2, p.getZ(), 10, 0.3, 0.2, 0.3, 0.05);
                w.spawnParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 0.2, p.getZ(), 3, 0.2, 0.1, 0.2, 0.02);
                Fx.dustAt(w, p.getPos().add(0, 0.3, 0), orange, 2.0f);
                for (LivingEntity t : around(p, 2.8)) {
                    hit(p, t, 6.0f, 0.2, 0.0, 6);
                }
            });
        }
        return "ability";
    }

    // ================================================================== FOUR ARMS

    /** Z: smashes the ground. Huge area damage and a blood-red shockwave. */
    private static String seismicSlam(ServerPlayerEntity player) {
        slam(player, 7.0, 45.0f);
        return "slam";
    }

    private static void slam(ServerPlayerEntity player, double radius, float damage) {
        ServerWorld world = player.getServerWorld();
        float[] red = Alien.FOUR_ARMS.color();
        BlockState below = world.getBlockState(player.getBlockPos().down());
        if (below.isAir()) {
            below = Blocks.STONE.getDefaultState();
        }
        final BlockState crack = below;
        for (LivingEntity t : around(player, radius)) {
            hit(player, t, damage, 2.5, 0.9, 0);
        }
        for (int r = 1; r <= (int) radius; r++) {
            final int rr = r;
            schedule(player, r / 2, p -> {
                ServerWorld w = p.getServerWorld();
                Vec3d base = p.getPos().add(0, 0.15, 0);
                Fx.ring(w, base, rr, red, 10 + rr * 8, 1.7f);
                for (int i = 0; i < 6 + rr * 3; i++) {
                    double ang = Math.PI * 2 * i / (6 + rr * 3);
                    w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, crack),
                            base.x + Math.cos(ang) * rr, base.y, base.z + Math.sin(ang) * rr,
                            3, 0.2, 0.3, 0.2, 0.25);
                }
                w.spawnParticles(ParticleTypes.POOF, base.x, base.y, base.z, 10, rr * 0.5, 0.1, rr * 0.5, 0.05);
            });
        }
        Vec3d c = player.getPos().add(0, 0.5, 0);
        world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        Fx.lightningBurst(world, c, red, 10, radius * 0.8);
        Fx.broadcast(world, c, "veins", Alien.FOUR_ARMS.colorInt(), 40);
        Fx.broadcast(world, c, "flash", 0xFF3030, 40);
        Fx.broadcast(world, c, "shake_l", 0, 40);
        sound(world, player, SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.6f, 0.5f);
        sound(world, player, SoundEvents.BLOCK_ANVIL_LAND, 1.2f, 0.4f);
        sound(world, player, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 1.0f, 0.7f);
    }

    /** C: four lightning-fast punches in front of you. */
    private static String quadPunch(ServerPlayerEntity player, MorphState state) {
        float[] red = Alien.FOUR_ARMS.color();
        for (int i = 0; i < 4; i++) {
            schedule(player, i * 3, p -> {
                ServerWorld w = p.getServerWorld();
                Vec3d eye = p.getEyePos();
                Vec3d dir = p.getRotationVec(1.0f).normalize();
                MorphState st = STATES.get(p.getUuid());
                if (st != null) {
                    triggerAnim(p, st, "attack");
                }
                for (double d = 0.8; d <= 5; d += 0.5) {
                    Vec3d pos = eye.add(dir.multiply(d)).subtract(0, 0.4, 0);
                    Fx.dustAt(w, pos, red, 1.6f);
                }
                for (LivingEntity t : alongRay(p, eye, dir, 5.5, 1.1)) {
                    hit(p, t, 22.0f, 1.2, 0.15, 0);
                    Vec3d c = t.getBoundingBox().getCenter();
                    w.spawnParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0, 0, 0, 0);
                    Fx.lightningBurst(w, c, red, 4, 1.6);
                }
                Fx.broadcast(w, p.getPos(), "shake_s", 0, 24);
                sound(w, p, SoundEvents.ENTITY_PLAYER_ATTACK_STRONG, 1.2f, 0.6f);
            });
        }
        return "attack";
    }

    /** B: a giant leap that ends with a crushing landing. */
    private static String titanLeap(ServerPlayerEntity player, MorphState state) {
        Vec3d look = player.getRotationVec(1.0f);
        launch(player, look.x * 1.5, 1.1 + Math.max(0, look.y) * 0.4, look.z * 1.5);
        state.leapSlam = true;
        state.leapAge = 0;
        ServerWorld world = player.getServerWorld();
        Fx.ring(world, player.getPos().add(0, 0.1, 0), 2.0, Alien.FOUR_ARMS.color(), 40, 1.5f);
        sound(world, player, SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.0f, 0.8f);
        return "ability";
    }

    private static void tickLeap(ServerPlayerEntity player, MorphState state) {
        if (!state.leapSlam) {
            return;
        }
        state.leapAge++;
        player.fallDistance = 0.0f;
        if (state.leapAge < 4) {
            return;
        }
        if (player.isOnGround() || state.leapAge > 120) {
            state.leapSlam = false;
            slam(player, 6.0, 50.0f);
            triggerAnim(player, state, "slam");
        }
    }

    // ================================================================== XLR8

    /** Z: a supersonic dash that damages everything on the path. */
    private static String sonicDash(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        Vec3d look = player.getRotationVec(1.0f);
        Vec3d dir = new Vec3d(look.x, 0, look.z).normalize();
        launch(player, dir.x * 3.0, 0.2 + Math.max(0, look.y) * 0.7, dir.z * 3.0);
        float[] blue = Alien.XLR8.color();
        Fx.ring(world, player.getPos().add(0, 0.2, 0), 1.5, blue, 40, 1.4f);
        Fx.ring(world, player.getPos().add(0, 1.0, 0), 2.2, blue, 50, 1.2f);
        Fx.broadcast(world, player.getPos(), "shake_m", 0, 30);
        sound(world, player, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.4f, 1.6f);
        sound(world, player, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 0.7f, 1.8f);
        Set<UUID> hitOnce = new HashSet<>();
        for (int i = 0; i < 10; i++) {
            schedule(player, i, p -> {
                ServerWorld w = p.getServerWorld();
                Vec3d pos = p.getPos().add(0, 1, 0);
                Vec3d back = p.getVelocity().normalize().multiply(-3.5);
                Fx.arc(w, pos, pos.add(back), blue, 0.5);
                Fx.arc(w, pos.add(0, 0.5, 0), pos.add(back).add(0, -0.4, 0.3), blue, 0.4);
                w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 12, 0.4, 0.5, 0.4, 0.3);
                w.spawnParticles(ParticleTypes.CLOUD, pos.x, pos.y - 0.6, pos.z, 4, 0.2, 0.1, 0.2, 0.02);
                for (LivingEntity t : around(p, 2.4)) {
                    if (hitOnce.add(t.getUuid())) {
                        hit(p, t, 35.0f, 1.6, 0.4, 0);
                        Fx.lightningBurst(w, t.getBoundingBox().getCenter(), blue, 5, 1.8);
                    }
                }
            });
        }
        return "ability";
    }

    /** C: THE WORLD. Time almost stops, the world turns grey and all your damage waits to land at once. */
    private static String timeStop(ServerPlayerEntity player, MorphState state) {
        if (state.timeStopTicks > 0) {
            player.sendMessage(Text.translatable("message.ben10.time_stop_active"), true);
            return null;
        }
        ServerWorld world = player.getServerWorld();
        state.timeStopTicks = TIME_STOP_TICKS;
        state.frozen.clear();
        state.storedDamage.clear();
        Vec3d c = player.getPos().add(0, 1, 0);
        Fx.broadcast(world, c, "timestop", TIME_STOP_TICKS, 64);
        Fx.broadcast(world, c, "shake_m", 0, 40);
        float[] white = new float[]{0.9f, 0.9f, 1.0f};
        for (int r = 1; r <= 12; r++) {
            final int rr = r;
            schedule(player, r, p -> Fx.ring(p.getServerWorld(), p.getPos().add(0, 0.2, 0), rr * 2.0, white, 20 + rr * 10, 1.5f));
        }
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, TIME_STOP_TICKS, 3, true, false, false));
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.HASTE, TIME_STOP_TICKS, 3, true, false, false));
        sound(world, player, SoundEvents.BLOCK_BELL_USE, 2.0f, 0.5f);
        sound(world, player, SoundEvents.BLOCK_BEACON_DEACTIVATE, 2.0f, 0.5f);
        sound(world, player, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.5f, 0.4f);
        return "pose";
    }

    private static void tickTimeStop(ServerPlayerEntity player, MorphState state) {
        ServerWorld world = player.getServerWorld();
        Box box = player.getBoundingBox().expand(40);
        for (Entity e : world.getOtherEntities(player, box)) {
            if (e instanceof AlienEntity) {
                continue;
            }
            if (e instanceof ProjectileEntity) {
                e.setVelocity(Vec3d.ZERO);
                e.setNoGravity(true);
                state.frozenProjectiles.add(e.getUuid());
            } else if (e instanceof MobEntity mob) {
                if (!mob.isAiDisabled()) {
                    mob.setAiDisabled(true);
                    state.aiDisabledByUs.add(mob.getUuid());
                }
                if (state.aiDisabledByUs.contains(mob.getUuid())) {
                    Vec3d v = mob.getVelocity();
                    mob.setVelocity(0, Math.min(v.y, 0.0), 0);
                    state.frozen.add(mob.getUuid());
                }
            } else if (e instanceof ServerPlayerEntity other && !other.isSpectator()) {
                other.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 10, 5, true, false, false));
            }
        }
        if (state.timeStopTicks % 6 == 0) {
            int shown = 0;
            for (UUID id : state.frozen) {
                Entity e = world.getEntity(id);
                if (e != null && shown++ < 14) {
                    Vec3d c = e.getBoundingBox().getCenter();
                    Fx.dustAt(world, c, new float[]{0.8f, 0.8f, 0.9f}, 1.1f);
                    world.spawnParticles(ParticleTypes.SNOWFLAKE, c.x, c.y, c.z, 1, 0.3, 0.4, 0.3, 0.0);
                }
            }
        }
        state.timeStopTicks--;
        if (state.timeStopTicks <= 0) {
            endTimeStop(player, state, true);
        }
    }

    private static void releaseFrozen(MinecraftServer server, MorphState state) {
        for (ServerWorld w : server.getWorlds()) {
            for (UUID id : state.aiDisabledByUs) {
                if (w.getEntity(id) instanceof MobEntity mob) {
                    mob.setAiDisabled(false);
                }
            }
            for (UUID id : state.frozenProjectiles) {
                Entity e = w.getEntity(id);
                if (e != null) {
                    e.setNoGravity(false);
                }
            }
        }
        state.aiDisabledByUs.clear();
        state.frozenProjectiles.clear();
    }

    /** Time starts again: all stored damage lands at the same moment. */
    private static void endTimeStop(ServerPlayerEntity player, MorphState state, boolean applyDamage) {
        ServerWorld world = player.getServerWorld();
        state.timeStopTicks = 0;
        releaseFrozen(player.server, state);
        Vec3d c = player.getPos().add(0, 1, 0);
        Fx.broadcast(world, c, "timestop_end", 0, 64);

        if (applyDamage) {
            float[] blue = Alien.XLR8.color();
            for (Map.Entry<UUID, Float> stored : state.storedDamage.entrySet()) {
                Entity e = world.getEntity(stored.getKey());
                if (e instanceof LivingEntity target && target.isAlive()) {
                    float total = stored.getValue() * 1.25f;
                    target.timeUntilRegen = 0;
                    target.damage(world.getDamageSources().playerAttack(player), total);
                    target.takeKnockback(1.6, player.getX() - target.getX(), player.getZ() - target.getZ());
                    target.addVelocity(0, 0.5, 0);
                    target.velocityModified = true;
                    Vec3d tc = target.getBoundingBox().getCenter();
                    Fx.lightningBurst(world, tc, blue, 7, 2.2);
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, tc.x, tc.y, tc.z, 3, 0.4, 0.4, 0.4, 0);
                    world.spawnParticles(ParticleTypes.CRIT, tc.x, tc.y, tc.z, 30, 0.5, 0.6, 0.5, 0.5);
                    world.spawnParticles(ParticleTypes.EXPLOSION, tc.x, tc.y, tc.z, 1, 0, 0, 0, 0);
                }
            }
            if (!state.storedDamage.isEmpty()) {
                Fx.broadcast(world, c, "flash", 0xFFFFFF, 50);
                Fx.broadcast(world, c, "shake_l", 0, 50);
            }
            sound(world, player, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.6f, 1.2f);
            sound(world, player, SoundEvents.BLOCK_BELL_RESONATE, 2.0f, 0.8f);
        }
        state.frozen.clear();
        state.storedDamage.clear();
        player.removeStatusEffect(StatusEffects.HASTE);
    }

    /** B: a spinning storm of blows around you. */
    private static String whirlwindBlitz(ServerPlayerEntity player) {
        float[] blue = Alien.XLR8.color();
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 40, 4, true, false, false));
        for (int i = 0; i < 6; i++) {
            final int step = i;
            schedule(player, i * 4, p -> {
                ServerWorld w = p.getServerWorld();
                Vec3d c = p.getPos().add(0, 1, 0);
                for (int k = 0; k < 3; k++) {
                    Fx.ring(w, p.getPos().add(0, 0.3 + k * 0.7, 0), 2.0 + step * 0.5, blue, 36, 1.3f);
                }
                Fx.lightningBurst(w, c, blue, 6, 4.5);
                w.spawnParticles(ParticleTypes.CLOUD, c.x, c.y - 0.5, c.z, 20, 2.0, 0.2, 2.0, 0.08);
                w.spawnParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 2, 1.5, 0.3, 1.5, 0);
                for (LivingEntity t : around(p, 5)) {
                    hit(p, t, 18.0f, 0.6, 0.25, 0);
                }
                Fx.broadcast(w, c, "shake_s", 0, 24);
                sound(w, p, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 1.4f + step * 0.1f);
            });
        }
        return "spin";
    }

    // ================================================================== DIAMONDHEAD

    /** Z: seven crystal shards that pierce everything. */
    private static String crystalBarrage(ServerPlayerEntity player) {
        for (int k = 0; k < 7; k++) {
            schedule(player, k * 2, p -> shootShard(p));
        }
        return "ability";
    }

    private static void shootShard(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Vec3d eye = player.getEyePos();
        Vec3d dir = player.getRotationVec(1.0f)
                .add((r.nextDouble() - 0.5) * 0.12, (r.nextDouble() - 0.5) * 0.12, (r.nextDouble() - 0.5) * 0.12)
                .normalize();
        float[] green = Alien.DIAMONDHEAD.color();
        BlockStateParticleEffect crystal = new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.EMERALD_BLOCK.getDefaultState());
        for (double d = 0.8; d <= 24; d += 0.4) {
            Vec3d p = eye.add(dir.multiply(d)).subtract(0, 0.3, 0);
            Fx.dustAt(world, p, green, 1.1f);
            if (((int) (d * 5)) % 4 == 0) {
                world.spawnParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
            }
            if (((int) (d * 5)) % 10 == 0) {
                world.spawnParticles(crystal, p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0.02);
            }
        }
        for (LivingEntity target : alongRay(player, eye, dir, 24, 0.9)) {
            hit(player, target, 20.0f, 0.4, 0.1, 0);
            Vec3d c = target.getBoundingBox().getCenter();
            world.spawnParticles(crystal, c.x, c.y, c.z, 14, 0.3, 0.4, 0.3, 0.1);
            Fx.burst(world, c, green, 10, 1.0);
        }
        sound(world, player, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.4f, 0.8f + r.nextFloat() * 0.8f);
        Fx.broadcast(world, player.getPos(), "shake_s", 0, 20);
    }

    /** C: crystal skin. Big absorption shield and heavy damage reduction for 10 seconds. */
    private static String diamondArmor(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 200, 4, true, false, true));
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 200, 3, true, false, true));
        float[] green = Alien.DIAMONDHEAD.color();
        Vec3d c = player.getPos().add(0, 1, 0);
        for (int i = 0; i < 4; i++) {
            Fx.ring(world, player.getPos().add(0, 0.2 + i * 0.6, 0), 1.2, green, 30, 1.4f);
        }
        Fx.lightningBurst(world, c, green, 8, 2.5);
        world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.EMERALD_BLOCK.getDefaultState()),
                c.x, c.y, c.z, 40, 0.6, 0.9, 0.6, 0.15);
        Fx.broadcast(world, c, "flash", 0x40FF90, 30);
        Fx.broadcast(world, c, "shake_s", 0, 24);
        sound(world, player, SoundEvents.BLOCK_AMETHYST_CLUSTER_BREAK, 1.6f, 0.6f);
        sound(world, player, SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 0.8f);
        return "pose";
    }

    /** B: a line of giant crystal spikes bursts out of the ground in front of you. */
    private static String spikeEruption(ServerPlayerEntity player) {
        Vec3d look = player.getRotationVec(1.0f);
        Vec3d dir = new Vec3d(look.x, 0, look.z).normalize();
        Vec3d start = player.getPos();
        float[] green = Alien.DIAMONDHEAD.color();
        BlockStateParticleEffect crystal = new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.EMERALD_BLOCK.getDefaultState());
        Set<UUID> hitOnce = new HashSet<>();
        for (int i = 1; i <= 16; i++) {
            final int step = i;
            schedule(player, i, p -> {
                ServerWorld w = p.getServerWorld();
                Vec3d base = start.add(dir.multiply(step * 1.1));
                for (double h = 0; h < 3.2; h += 0.25) {
                    Vec3d pos = base.add(0, h, 0);
                    w.spawnParticles(crystal, pos.x, pos.y, pos.z, 3, 0.25 * (1 - h / 4), 0.05, 0.25 * (1 - h / 4), 0.02);
                    Fx.dustAt(w, pos, green, 1.5f);
                }
                w.spawnParticles(ParticleTypes.END_ROD, base.x, base.y + 3.0, base.z, 4, 0.1, 0.1, 0.1, 0.05);
                Fx.arc(w, base.add(0, 0.1, 0), base.add(0, 3.4, 0), green, 0.3);
                for (LivingEntity t : living(p, new Box(base.x - 2, base.y - 1, base.z - 2, base.x + 2, base.y + 4, base.z + 2))) {
                    if (hitOnce.add(t.getUuid())) {
                        hit(p, t, 30.0f, 0.3, 1.0, 0);
                    }
                }
                sound(w, p, SoundEvents.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 0.5f + step * 0.03f);
                if (step % 4 == 0) {
                    Fx.broadcast(w, base, "shake_s", 0, 24);
                }
            });
        }
        return "slam";
    }
}
