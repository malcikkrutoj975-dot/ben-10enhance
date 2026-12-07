package com.ben10mod.network;

import com.ben10mod.Ben10Mod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Server -> client: "this player does / does not wear an Omnitrix". */
public record WornSyncPayload(int entityId, boolean worn) implements CustomPayload {
    public static final Id<WornSyncPayload> ID = new Id<>(Ben10Mod.id("worn_sync"));
    public static final PacketCodec<RegistryByteBuf, WornSyncPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, WornSyncPayload::entityId,
            PacketCodecs.BOOL, WornSyncPayload::worn,
            WornSyncPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
