package com.ben10mod.network;

import com.ben10mod.Ben10Mod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Server -> client: play a screen effect at a position. */
public record FxPayload(String effect, double x, double y, double z, int param) implements CustomPayload {
    public static final Id<FxPayload> ID = new Id<>(Ben10Mod.id("fx"));
    public static final PacketCodec<RegistryByteBuf, FxPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, FxPayload::effect,
            PacketCodecs.DOUBLE, FxPayload::x,
            PacketCodecs.DOUBLE, FxPayload::y,
            PacketCodecs.DOUBLE, FxPayload::z,
            PacketCodecs.VAR_INT, FxPayload::param,
            FxPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
