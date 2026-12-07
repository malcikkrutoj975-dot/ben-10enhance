package com.ben10mod.entity;

import com.ben10mod.alien.Alien;
import com.ben10mod.morph.MorphManager;
import com.ben10mod.morph.MorphTracker;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * The visible body of a transformed player.
 *
 * The real player stays in the game (hitbox, inventory, controls). This entity is a "visual shell":
 * every tick it copies the position/rotation of its owner, and the normal player model is hidden on
 * the client (see LivingEntityRendererMixin). Animations are chosen from what the owner is doing.
 */
public class AlienEntity extends PathAwareEntity implements GeoEntity {
    private static final TrackedData<String> ALIEN =
            DataTracker.registerData(AlienEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<Optional<UUID>> OWNER =
            DataTracker.registerData(AlienEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.alien.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.alien.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.alien.run");
    private static final RawAnimation FALL = RawAnimation.begin().thenLoop("animation.alien.fall");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.alien.attack");
    private static final RawAnimation ABILITY = RawAnimation.begin().thenPlay("animation.alien.ability");
    private static final RawAnimation SLAM = RawAnimation.begin().thenPlay("animation.alien.slam");
    private static final RawAnimation SPIN = RawAnimation.begin().thenPlay("animation.alien.spin");
    private static final RawAnimation POSE = RawAnimation.begin().thenPlay("animation.alien.pose");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private boolean ownerWasSwinging;

    public AlienEntity(EntityType<? extends AlienEntity> type, World world) {
        super(type, world);
        this.noClip = true;
        this.setNoGravity(true);
        this.setAiDisabled(true);
        this.setPersistent();
        this.setInvulnerable(true);
    }

    public static DefaultAttributeContainer.Builder createAlienAttributes() {
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0);
    }

    // ------------------------------------------------------------------ data

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(ALIEN, Alien.HEATBLAST.id());
        builder.add(OWNER, Optional.empty());
    }

    public Alien getAlien() {
        return Alien.byId(this.dataTracker.get(ALIEN));
    }

    public void setAlien(Alien alien) {
        this.dataTracker.set(ALIEN, alien.id());
    }

    @Nullable
    public UUID getOwnerUuid() {
        return this.dataTracker.get(OWNER).orElse(null);
    }

    public void setOwnerUuid(@Nullable UUID uuid) {
        this.dataTracker.set(OWNER, Optional.ofNullable(uuid));
    }

    @Nullable
    public PlayerEntity getOwnerPlayer() {
        UUID uuid = getOwnerUuid();
        return uuid == null ? null : this.getWorld().getPlayerByUuid(uuid);
    }

    // ------------------------------------------------------------------ ghost behaviour

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public void tick() {
        PlayerEntity owner = getOwnerPlayer();
        if (owner != null) {
            followOwner(owner);
        }
        super.tick();

        if (owner == null) {
            // Owner is gone (logged out / far away / server restarted): this shell has no reason to exist.
            if (!this.getWorld().isClient) {
                this.discard();
            }
            return;
        }

        followOwner(owner);

        if (this.getWorld().isClient) {
            MorphTracker.mark(owner.getUuid(), this.getWorld().getTime());
        } else {
            if (!MorphManager.isMorphedInto(owner, getAlien())) {
                this.discard();
                return;
            }
            // Play the attack animation when the player swings his arm.
            boolean swinging = owner.handSwinging;
            if (swinging && !ownerWasSwinging) {
                this.triggerAnim("action", "attack");
            }
            ownerWasSwinging = swinging;
        }
    }

    private void followOwner(PlayerEntity owner) {
        this.prevX = owner.prevX;
        this.prevY = owner.prevY;
        this.prevZ = owner.prevZ;
        this.lastRenderX = owner.lastRenderX;
        this.lastRenderY = owner.lastRenderY;
        this.lastRenderZ = owner.lastRenderZ;
        this.setPosition(owner.getX(), owner.getY(), owner.getZ());

        // The model looks where the player looks.
        this.prevYaw = owner.prevHeadYaw;
        this.prevPitch = 0.0f;
        this.setYaw(owner.headYaw);
        this.setPitch(0.0f);
        this.prevBodyYaw = owner.prevHeadYaw;
        this.bodyYaw = owner.headYaw;
        this.prevHeadYaw = owner.prevHeadYaw;
        this.headYaw = owner.headYaw;

        this.setSneaking(owner.isSneaking());
    }

    // ------------------------------------------------------------------ animations

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, this::mainPredicate));
        controllers.add(new AnimationController<>(this, "action", state -> PlayState.STOP)
                .triggerableAnim("attack", ATTACK)
                .triggerableAnim("ability", ABILITY)
                .triggerableAnim("slam", SLAM)
                .triggerableAnim("spin", SPIN)
                .triggerableAnim("pose", POSE));
    }

    private PlayState mainPredicate(AnimationState<AlienEntity> state) {
        PlayerEntity owner = getOwnerPlayer();
        RawAnimation animation = IDLE;
        if (owner != null) {
            double dx = owner.getX() - owner.prevX;
            double dz = owner.getZ() - owner.prevZ;
            double horizontalSq = dx * dx + dz * dz;
            boolean inAir = !owner.isOnGround() && !owner.isTouchingWater() && !owner.isClimbing();

            if (inAir && owner.getVelocity().y < -0.2) {
                animation = FALL;
            } else if (horizontalSq > 0.06 || (owner.isSprinting() && horizontalSq > 0.002)) {
                animation = RUN;
            } else if (horizontalSq > 0.0004) {
                animation = WALK;
            }
        }
        return state.setAndContinue(animation);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
