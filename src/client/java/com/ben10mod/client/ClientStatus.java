package com.ben10mod.client;

import com.ben10mod.alien.Alien;
import com.ben10mod.network.StatusPayload;
import org.jetbrains.annotations.Nullable;

/** Own alien form info for the HUD (filled by StatusPayload, counted down locally between packets). */
public final class ClientStatus {
    @Nullable
    public static Alien alien;
    public static int ticksLeft;
    public static final int[] COOLDOWNS = new int[Alien.ABILITY_COUNT];

    private ClientStatus() {
    }

    public static void update(StatusPayload payload) {
        alien = Alien.byIdOrNull(payload.alienId());
        ticksLeft = payload.ticksLeft();
        COOLDOWNS[0] = payload.cd1();
        COOLDOWNS[1] = payload.cd2();
        COOLDOWNS[2] = payload.cd3();
    }

    public static void tick() {
        if (alien == null) {
            return;
        }
        if (ticksLeft > 0) {
            ticksLeft--;
        }
        for (int i = 0; i < COOLDOWNS.length; i++) {
            if (COOLDOWNS[i] > 0) {
                COOLDOWNS[i]--;
            }
        }
    }

    public static void clear() {
        alien = null;
        ticksLeft = 0;
    }
}
