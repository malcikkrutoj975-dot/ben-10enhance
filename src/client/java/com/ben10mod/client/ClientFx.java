package com.ben10mod.client;

import com.ben10mod.Ben10Mod;
import com.ben10mod.mixin.client.GameRendererAccessor;
import com.ben10mod.network.FxPayload;
import java.util.Random;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Client-side screen effects: flash, camera shake, red veins, grey "time stop" world. */
public final class ClientFx {
    public static final Identifier VEINS = Ben10Mod.id("textures/gui/veins.png");
    private static final Identifier TIMESTOP_SHADER = Ben10Mod.id("shaders/post/timestop.json");
    private static final Random RANDOM = new Random();

    // flash
    private static int flashTicks;
    private static int flashMax = 1;
    private static int flashColor;
    private static float flashStrength;
    // veins
    private static int veinTicks;
    private static int veinMax = 1;
    private static int veinColor;
    private static float veinStrength;
    // shake
    private static int shakeTicks;
    private static int shakeMax = 1;
    private static float shakeAmp;
    // time stop
    private static int grayTicks;
    private static boolean grayActive;

    private ClientFx() {
    }

    public static void handle(FxPayload fx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) {
            return;
        }
        double dist = mc.player.getPos().distanceTo(new Vec3d(fx.x(), fx.y(), fx.z()));
        float near = (float) MathHelper.clamp(1.0 - dist / 40.0, 0.0, 1.0);

        switch (fx.effect()) {
            case "flash" -> {
                if (near > 0.05f) {
                    flashColor = fx.param();
                    flashMax = flashTicks = 8;
                    flashStrength = 0.75f * near;
                }
            }
            case "veins" -> {
                if (near > 0.05f) {
                    veinColor = fx.param();
                    veinMax = veinTicks = 24;
                    veinStrength = Math.min(1.0f, near * 1.3f);
                }
            }
            case "shake_s" -> shake(near, 0.8f, 6);
            case "shake_m" -> shake(near, 1.8f, 10);
            case "shake_l" -> shake(near, 3.6f, 18);
            case "timestop" -> {
                if (near > 0.0f) {
                    grayTicks = fx.param();
                }
            }
            case "timestop_end" -> grayTicks = 0;
            default -> {
            }
        }
    }

    private static void shake(float near, float amp, int ticks) {
        if (near <= 0.02f) {
            return;
        }
        float a = amp * near;
        if (shakeTicks <= 0 || a >= shakeAmp) {
            shakeAmp = a;
            shakeMax = shakeTicks = ticks;
        }
    }

    public static void tick(MinecraftClient mc) {
        if (flashTicks > 0) {
            flashTicks--;
        }
        if (veinTicks > 0) {
            veinTicks--;
        }
        if (shakeTicks > 0) {
            shakeTicks--;
        }
        if (grayTicks > 0) {
            grayTicks--;
        }
        boolean wantGray = grayTicks > 0 && mc.player != null;
        if (wantGray && !grayActive) {
            ((GameRendererAccessor) mc.gameRenderer).ben10$loadPostProcessor(TIMESTOP_SHADER);
            grayActive = true;
        } else if (!wantGray && grayActive) {
            mc.gameRenderer.disablePostProcessor();
            grayActive = false;
        }
    }

    public static void reset() {
        flashTicks = veinTicks = shakeTicks = grayTicks = 0;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (grayActive) {
            mc.gameRenderer.disablePostProcessor();
            grayActive = false;
        }
    }

    // ---- values for rendering

    public static float flashAlpha() {
        return flashTicks <= 0 ? 0 : flashStrength * flashTicks / (float) flashMax;
    }

    public static int flashColor() {
        return flashColor;
    }

    public static float veinAlpha() {
        if (veinTicks <= 0) {
            return 0;
        }
        float t = veinTicks / (float) veinMax;
        return veinStrength * Math.min(1.0f, t * 2.2f);
    }

    public static int veinColor() {
        return veinColor;
    }

    public static boolean timeStopActive() {
        return grayActive;
    }

    public static int timeStopTicks() {
        return grayTicks;
    }

    /** Camera shake in degrees; call once per frame. */
    public static float shakeOffset() {
        if (shakeTicks <= 0) {
            return 0;
        }
        float fade = shakeTicks / (float) shakeMax;
        return (RANDOM.nextFloat() - 0.5f) * 2.0f * shakeAmp * fade;
    }
}
