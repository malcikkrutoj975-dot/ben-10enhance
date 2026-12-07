package com.ben10mod.network;

import com.ben10mod.Ben10Mod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Server -> client: current alien form, time left and cooldowns (for the HUD). Empty id = human. */
public record StatusPayload(String alienId, int ticksLeft, int cd1, int cd2, int cd3) implements CustomPayload {
    public static final Id<StatusPayload> ID = new Id<>(Ben10Mod.id("status"));
    public static final PacketCodec<RegistryByteBuf, StatusPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, StatusPayload::alienId,
            PacketCodecs.VAR_INT, StatusPayload::ticksLeft,
            PacketCodecs.VAR_INT, StatusPayload::cd1,
            PacketCodecs.VAR_INT, StatusPayload::cd2,
            PacketCodecs.VAR_INT, StatusPayload::cd3,
            StatusPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
