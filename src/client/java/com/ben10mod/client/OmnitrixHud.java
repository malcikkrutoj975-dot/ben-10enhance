package com.ben10mod.client;

import com.ben10mod.alien.Alien;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;

/** HUD: form timer, three ability slots with cooldowns, and the screen effects (flash / veins). */
public final class OmnitrixHud {
    private static final String[] KEYS = {"Z", "C", "B"};

    private OmnitrixHud() {
    }

    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) {
            return;
        }
        int w = ctx.getScaledWindowWidth();
        int h = ctx.getScaledWindowHeight();

        renderVeins(ctx, w, h);
        renderFlash(ctx, w, h);
        if (ClientFx.timeStopActive()) {
            renderTimeStop(ctx, mc.textRenderer, w, h);
        }
        if (ClientStatus.alien != null) {
            renderAbilities(ctx, mc.textRenderer, w, h);
        }
    }

    private static void renderVeins(DrawContext ctx, int w, int h) {
        float a = ClientFx.veinAlpha();
        if (a <= 0.01f) {
            return;
        }
        int c = ClientFx.veinColor();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.setShaderColor(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f, a);
        ctx.drawTexture(ClientFx.VEINS, 0, 0, w, h, 0f, 0f, 512, 512, 512, 512);
        ctx.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    private static void renderFlash(DrawContext ctx, int w, int h) {
        float a = ClientFx.flashAlpha();
        if (a <= 0.01f) {
            return;
        }
        int alpha = Math.min(255, (int) (a * 255));
        ctx.fill(0, 0, w, h, (alpha << 24) | (ClientFx.flashColor() & 0xFFFFFF));
    }

    private static void renderTimeStop(DrawContext ctx, TextRenderer font, int w, int h) {
        // dark vignette bars like a manga panel
        int bar = h / 12;
        ctx.fill(0, 0, w, bar, 0x66000000);
        ctx.fill(0, h - bar, w, h, 0x66000000);
        int seconds = ClientFx.timeStopTicks() / 20;
        Text text = Text.translatable("hud.ben10.time_stop", seconds);
        ctx.drawCenteredTextWithShadow(font, text, w / 2, bar / 2 - 4, 0xE8E8FF);
    }

    private static void renderAbilities(DrawContext ctx, TextRenderer font, int w, int h) {
        Alien alien = ClientStatus.alien;
        int color = 0xFF000000 | alien.colorInt();
        int slot = 30;
        int gap = 6;
        int total = Alien.ABILITY_COUNT * slot + (Alien.ABILITY_COUNT - 1) * gap;
        int x0 = w - total - 10;
        int y0 = h - slot - 36;

        // form timer
        int seconds = Math.max(0, ClientStatus.ticksLeft / 20);
        float frac = Math.max(0f, Math.min(1f, ClientStatus.ticksLeft / (float) com.ben10mod.morph.MorphManager.MORPH_DURATION));
        int barW = total;
        ctx.fill(x0 - 1, y0 - 22, x0 + barW + 1, y0 - 12, 0xAA000000);
        ctx.fill(x0, y0 - 21, x0 + (int) (barW * frac), y0 - 13, color);
        ctx.drawTextWithShadow(font, alien.displayName(), x0, y0 - 34, 0xFFFFFFFF);
        String time = (seconds / 60) + ":" + String.format("%02d", seconds % 60);
        ctx.drawTextWithShadow(font, time, x0 + barW - font.getWidth(time), y0 - 34, color);

        for (int i = 0; i < Alien.ABILITY_COUNT; i++) {
            int x = x0 + i * (slot + gap);
            int cd = ClientStatus.COOLDOWNS[i];
            int max = Math.max(1, alien.cooldown(i));
            boolean ready = cd <= 0;
            // frame
            ctx.fill(x - 1, y0 - 1, x + slot + 1, y0 + slot + 1, ready ? color : 0xFF303030);
            ctx.fill(x, y0, x + slot, y0 + slot, 0xFF101418);
            // glow fill when ready, cooldown sweep otherwise
            if (ready) {
                ctx.fill(x + 2, y0 + 2, x + slot - 2, y0 + slot - 2, (0x55 << 24) | alien.colorInt());
            } else {
                int fill = (int) ((slot - 2) * (cd / (float) max));
                ctx.fill(x + 1, y0 + 1, x + slot - 1, y0 + 1 + fill, 0xCC000000);
            }
            ctx.drawCenteredTextWithShadow(font, Text.literal(KEYS[i]), x + slot / 2, y0 + 5, 0xFFFFFFFF);
            if (!ready) {
                String s = String.valueOf((cd + 19) / 20);
                ctx.drawCenteredTextWithShadow(font, Text.literal(s), x + slot / 2, y0 + 16, 0xFFFFAA33);
            } else {
                ctx.drawCenteredTextWithShadow(font, Text.literal("\u25CF"), x + slot / 2, y0 + 16, color);
            }
        }
    }
}
