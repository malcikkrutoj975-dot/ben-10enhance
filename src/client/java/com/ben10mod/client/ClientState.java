package com.ben10mod.client;

import java.util.HashSet;
import java.util.Set;

/** What the client knows about other players' Omnitrixes (filled by WornSyncPayload). */
public final class ClientState {
    private static final Set<Integer> WORN = new HashSet<>();

    private ClientState() {
    }

    public static void setWorn(int entityId, boolean worn) {
        if (worn) {
            WORN.add(entityId);
        } else {
            WORN.remove(entityId);
        }
    }

    public static boolean isWorn(int entityId) {
        return WORN.contains(entityId);
    }

    public static void clear() {
        WORN.clear();
    }
}
