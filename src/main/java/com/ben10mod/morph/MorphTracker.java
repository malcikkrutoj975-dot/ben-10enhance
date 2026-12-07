package com.ben10mod.morph;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.player.PlayerEntity;

/**
 * Client-side helper: remembers which players currently have an alien model on them
 * so the renderer can hide the normal player model. Filled by AlienEntity.tick() on the client.
 */
public final class MorphTracker {
    private static final Map<UUID, Long> LAST_SEEN = new HashMap<>();

    private MorphTracker() {
    }

    public static void mark(UUID player, long worldTime) {
        LAST_SEEN.put(player, worldTime);
    }

    public static boolean isMorphed(PlayerEntity player) {
        Long seen = LAST_SEEN.get(player.getUuid());
        if (seen == null) {
            return false;
        }
        long diff = player.getWorld().getTime() - seen;
        return diff >= -5 && diff <= 3;
    }

    public static void clear() {
        LAST_SEEN.clear();
    }
}
