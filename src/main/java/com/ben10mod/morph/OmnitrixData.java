package com.ben10mod.morph;

import com.ben10mod.network.WornSyncPayload;
import com.ben10mod.registry.ModItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/**
 * "Is this player wearing an Omnitrix?" is stored as an entity command tag.
 * Command tags are saved in the player's NBT automatically, so no custom persistence is needed.
 */
public final class OmnitrixData {
    public static final String WORN_TAG = "ben10_omnitrix_worn";

    private OmnitrixData() {
    }

    public static boolean isWorn(PlayerEntity player) {
        return player.getCommandTags().contains(WORN_TAG);
    }

    /** Puts the Omnitrix on. Returns false if the player already wears one. */
    public static boolean equip(ServerPlayerEntity player) {
        if (isWorn(player)) {
            player.sendMessage(Text.translatable("message.ben10.already_worn"), true);
            return false;
        }
        player.addCommandTag(WORN_TAG);
        sync(player);
        player.sendMessage(Text.translatable("message.ben10.equipped"), true);
        return true;
    }

    /** Takes the Omnitrix off and gives the item back. */
    public static void unequip(ServerPlayerEntity player) {
        if (!isWorn(player)) {
            return;
        }
        MorphManager.revert(player);
        player.removeCommandTag(WORN_TAG);
        sync(player);
        player.giveItemStack(new ItemStack(ModItems.OMNITRIX));
        player.sendMessage(Text.translatable("message.ben10.unequipped"), true);
    }

    /** Sends the current state of this player to himself and everybody who sees him. */
    public static void sync(ServerPlayerEntity player) {
        WornSyncPayload payload = new WornSyncPayload(player.getId(), isWorn(player));
        ServerPlayNetworking.send(player, payload);
        for (ServerPlayerEntity other : PlayerLookup.tracking(player)) {
            ServerPlayNetworking.send(other, payload);
        }
    }

    public static void registerEvents() {
        // A player joins: tell him about his own Omnitrix.
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.getPlayer()));

        // A player starts seeing another player: tell him whether that player wears an Omnitrix.
        EntityTrackingEvents.START_TRACKING.register((trackedEntity, observer) -> {
            if (trackedEntity instanceof ServerPlayerEntity subject && isWorn(subject)) {
                ServerPlayNetworking.send(observer, new WornSyncPayload(subject.getId(), true));
            }
        });

        // Death / End portal respawn: the new player entity must keep the tag.
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            if (isWorn(oldPlayer)) {
                newPlayer.addCommandTag(WORN_TAG);
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> sync(newPlayer));
    }
}
