package com.ben10mod.network;

import com.ben10mod.Ben10Mod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Client -> server: "transform into this alien". */
public record SelectAlienPayload(String alienId) implements CustomPayload {
    public static final Id<SelectAlienPayload> ID = new Id<>(Ben10Mod.id("select_alien"));
    public static final PacketCodec<RegistryByteBuf, SelectAlienPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.STRING, SelectAlienPayload::alienId, SelectAlienPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
