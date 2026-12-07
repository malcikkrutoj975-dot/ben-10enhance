package com.ben10mod.network;

import com.ben10mod.Ben10Mod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Client -> server: "use ability number slot (0..2) of the current alien". */
public record AbilityPayload(int slot) implements CustomPayload {
    public static final Id<AbilityPayload> ID = new Id<>(Ben10Mod.id("ability"));
    public static final PacketCodec<RegistryByteBuf, AbilityPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.VAR_INT, AbilityPayload::slot, AbilityPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
