package com.ben10mod.morph;

import com.ben10mod.alien.Alien;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-side state of a transformed player. */
public final class MorphState {
    public final Alien alien;
    public int ticksLeft;
    public final int[] cooldowns = new int[Alien.ABILITY_COUNT];
    public UUID entityUuid;

    // Four Arms: Titan Leap waits for the landing
    public boolean leapSlam;
    public int leapAge;

    // XLR8: Time Stop
    public int timeStopTicks;
    public final Set<UUID> frozen = new HashSet<>();
    public final Set<UUID> aiDisabledByUs = new HashSet<>();
    public final Set<UUID> frozenProjectiles = new HashSet<>();
    public final Map<UUID, Float> storedDamage = new HashMap<>();

    public MorphState(Alien alien, int ticksLeft) {
        this.alien = alien;
        this.ticksLeft = ticksLeft;
    }
}
