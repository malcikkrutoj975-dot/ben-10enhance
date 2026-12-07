package com.ben10mod.network;

import com.ben10mod.alien.Alien;
import com.ben10mod.morph.MorphManager;
import com.ben10mod.morph.OmnitrixData;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void register() {
        // Client -> server
        PayloadTypeRegistry.playC2S().register(SelectAlienPayload.ID, SelectAlienPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RevertPayload.ID, RevertPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(AbilityPayload.ID, AbilityPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RemoveOmnitrixPayload.ID, RemoveOmnitrixPayload.CODEC);
        // Server -> client
        PayloadTypeRegistry.playS2C().register(WornSyncPayload.ID, WornSyncPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(FxPayload.ID, FxPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(StatusPayload.ID, StatusPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SelectAlienPayload.ID, (payload, context) ->
                MorphManager.transform(context.player(), Alien.byIdOrNull(payload.alienId())));

        ServerPlayNetworking.registerGlobalReceiver(RevertPayload.ID, (payload, context) ->
                MorphManager.revert(context.player()));

        ServerPlayNetworking.registerGlobalReceiver(AbilityPayload.ID, (payload, context) ->
                MorphManager.useAbility(context.player(), payload.slot()));

        ServerPlayNetworking.registerGlobalReceiver(RemoveOmnitrixPayload.ID, (payload, context) ->
                OmnitrixData.unequip(context.player()));
    }
}
