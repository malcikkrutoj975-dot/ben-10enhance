package com.ben10mod.network;

import com.ben10mod.Ben10Mod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Client -> server: "turn back into a human". */
public record RevertPayload() implements CustomPayload {
    public static final Id<RevertPayload> ID = new Id<>(Ben10Mod.id("revert"));
    public static final PacketCodec<RegistryByteBuf, RevertPayload> CODEC = PacketCodec.unit(new RevertPayload());

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
