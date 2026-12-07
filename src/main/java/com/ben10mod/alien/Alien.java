package com.ben10mod.alien;

import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/**
 * All aliens available in the Omnitrix.
 * Each alien has 3 abilities (keys Z / C / B). Cooldowns are in ticks (20 ticks = 1 second).
 */
public enum Alien {
    HEATBLAST("heatblast", 1.0f, new float[]{1.00f, 0.45f, 0.08f}, new int[]{100, 220, 180}),
    FOUR_ARMS("four_arms", 1.3f, new float[]{0.95f, 0.10f, 0.10f}, new int[]{140, 160, 240}),
    XLR8("xlr8", 1.0f, new float[]{0.25f, 0.65f, 1.00f}, new int[]{100, 700, 240}),
    DIAMONDHEAD("diamondhead", 1.1f, new float[]{0.20f, 0.95f, 0.55f}, new int[]{110, 300, 200});

    public static final int ABILITY_COUNT = 3;

    private final String id;
    private final float scale;
    private final float[] color;
    private final int[] cooldowns;

    Alien(String id, float scale, float[] color, int[] cooldowns) {
        this.id = id;
        this.scale = scale;
        this.color = color;
        this.cooldowns = cooldowns;
    }

    public String id() {
        return id;
    }

    /** Size multiplier of the player's body and of the 3D model. */
    public float scale() {
        return scale;
    }

    /** Theme colour (r, g, b in 0..1) used by effects and the HUD. */
    public float[] color() {
        return color;
    }

    public int colorInt() {
        return ((int) (color[0] * 255) << 16) | ((int) (color[1] * 255) << 8) | (int) (color[2] * 255);
    }

    public int cooldown(int slot) {
        return cooldowns[slot];
    }

    public String translationKey() {
        return "alien.ben10." + id;
    }

    public Text displayName() {
        return Text.translatable(translationKey());
    }

    public Text abilityName(int slot) {
        return Text.translatable("ability.ben10." + id + "." + (slot + 1));
    }

    @Nullable
    public static Alien byIdOrNull(String id) {
        for (Alien alien : values()) {
            if (alien.id.equals(id)) {
                return alien;
            }
        }
        return null;
    }

    public static Alien byId(String id) {
        Alien alien = byIdOrNull(id);
        return alien == null ? HEATBLAST : alien;
    }
}
