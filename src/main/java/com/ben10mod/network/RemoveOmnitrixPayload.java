package com.ben10mod.network;

import com.ben10mod.Ben10Mod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Client -> server: "take the Omnitrix off my wrist". */
public record RemoveOmnitrixPayload() implements CustomPayload {
    public static final Id<RemoveOmnitrixPayload> ID = new Id<>(Ben10Mod.id("remove_omnitrix"));
    public static final PacketCodec<RegistryByteBuf, RemoveOmnitrixPayload> CODEC =
            PacketCodec.unit(new RemoveOmnitrixPayload());

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
