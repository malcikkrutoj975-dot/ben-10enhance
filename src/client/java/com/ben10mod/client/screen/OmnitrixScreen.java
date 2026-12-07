package com.ben10mod.client.screen;

import com.ben10mod.alien.Alien;
import com.ben10mod.network.RemoveOmnitrixPayload;
import com.ben10mod.network.RevertPayload;
import com.ben10mod.network.SelectAlienPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.text.Text;

/** The Omnitrix dial: pick an alien (or turn back). Opened with the V key. */
public class OmnitrixScreen extends Screen {
    private static final int BUTTON_WIDTH = 160;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 4;
    private static final int GREEN = 0x6BFF3B;

    private final List<ButtonWidget> alienButtons = new ArrayList<>();
    private int top;

    public OmnitrixScreen() {
        super(Text.translatable("screen.ben10.omnitrix"));
    }

    @Override
    protected void init() {
        Alien[] aliens = Alien.values();
        int rows = aliens.length + 2;
        int total = rows * (BUTTON_HEIGHT + GAP) + 10;
        this.top = Math.max(30, (this.height - total) / 2 + 12);
        int x = (this.width - BUTTON_WIDTH) / 2;
        int y = this.top;

        alienButtons.clear();
        for (Alien alien : aliens) {
            ButtonWidget button = ButtonWidget.builder(alien.displayName(), b -> {
                ClientPlayNetworking.send(new SelectAlienPayload(alien.id()));
                this.close();
            }).dimensions(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
            alienButtons.add(button);
            this.addDrawableChild(button);
            y += BUTTON_HEIGHT + GAP;
        }

        y += 10;
        this.addDrawableChild(ButtonWidget.builder(Text.translatable("screen.ben10.revert"), button -> {
            ClientPlayNetworking.send(new RevertPayload());
            this.close();
        }).dimensions(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        y += BUTTON_HEIGHT + GAP;

        this.addDrawableChild(ButtonWidget.builder(Text.translatable("screen.ben10.take_off"), button -> {
            ClientPlayNetworking.send(new RemoveOmnitrixPayload());
            this.close();
        }).dimensions(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, this.top - 22, GREEN);

        // Ability info of the hovered alien
        Alien[] aliens = Alien.values();
        for (int i = 0; i < alienButtons.size(); i++) {
            ButtonWidget button = alienButtons.get(i);
            if (button.isHovered()) {
                Alien alien = aliens[i];
                int px = button.getX() + BUTTON_WIDTH + 14;
                int py = button.getY() - 6;
                int color = 0xFF000000 | alien.colorInt();
                context.fill(px - 6, py - 6, px + 140, py + 62, 0xCC000000);
                context.fill(px - 6, py - 6, px - 4, py + 62, color);
                context.drawTextWithShadow(this.textRenderer, alien.displayName(), px, py, color);
                String[] keys = {"Z", "C", "B"};
                for (int k = 0; k < Alien.ABILITY_COUNT; k++) {
                    context.drawTextWithShadow(this.textRenderer,
                            Text.literal("[" + keys[k] + "] ").append(alien.abilityName(k)), px, py + 14 + k * 14, 0xFFFFFFFF);
                }
            }
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
