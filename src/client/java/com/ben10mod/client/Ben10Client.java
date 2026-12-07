package com.ben10mod.client;

import com.ben10mod.client.render.AlienRenderer;
import com.ben10mod.client.render.OmnitrixFeatureRenderer;
import com.ben10mod.client.screen.OmnitrixScreen;
import com.ben10mod.morph.MorphTracker;
import com.ben10mod.network.AbilityPayload;
import com.ben10mod.network.RevertPayload;
import com.ben10mod.network.FxPayload;
import com.ben10mod.network.StatusPayload;
import com.ben10mod.network.WornSyncPayload;
import com.ben10mod.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class Ben10Client implements ClientModInitializer {
    private static final String CATEGORY = "key.categories.ben10";

    private static KeyBinding menuKey;
    private static KeyBinding[] abilityKeys;
    private static KeyBinding revertKey;

    @Override
    public void onInitializeClient() {
        // 3D alien models
        EntityRendererRegistry.register(ModEntities.ALIEN, AlienRenderer::new);

        // 3D Omnitrix on the wrist of every player who wears one
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register(
                (entityType, entityRenderer, registrationHelper, context) -> {
                    if (entityRenderer instanceof PlayerEntityRenderer playerRenderer) {
                        registrationHelper.register(new OmnitrixFeatureRenderer(playerRenderer));
                    }
                });

        // Server tells us who wears an Omnitrix
        ClientPlayNetworking.registerGlobalReceiver(WornSyncPayload.ID,
                (payload, context) -> ClientState.setWorn(payload.entityId(), payload.worn()));
        ClientPlayNetworking.registerGlobalReceiver(FxPayload.ID, (payload, context) -> ClientFx.handle(payload));
        ClientPlayNetworking.registerGlobalReceiver(StatusPayload.ID, (payload, context) -> ClientStatus.update(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientState.clear();
            MorphTracker.clear();
            ClientStatus.clear();
            ClientFx.reset();
        });

        // HUD + screen effects
        HudRenderCallback.EVENT.register(OmnitrixHud::render);

        // Keys
        menuKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.ben10.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY));
        abilityKeys = new KeyBinding[]{
                KeyBindingHelper.registerKeyBinding(
                        new KeyBinding("key.ben10.ability1", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY)),
                KeyBindingHelper.registerKeyBinding(
                        new KeyBinding("key.ben10.ability2", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, CATEGORY)),
                KeyBindingHelper.registerKeyBinding(
                        new KeyBinding("key.ben10.ability3", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY))};
        revertKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.ben10.revert", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientFx.tick(client);
            ClientStatus.tick();
            if (client.player == null) {
                return;
            }
            while (menuKey.wasPressed()) {
                if (client.currentScreen == null) {
                    if (ClientState.isWorn(client.player.getId())) {
                        client.setScreen(new OmnitrixScreen());
                    } else {
                        client.player.sendMessage(Text.translatable("message.ben10.no_omnitrix"), true);
                    }
                }
            }
            for (int i = 0; i < abilityKeys.length; i++) {
                while (abilityKeys[i].wasPressed()) {
                    if (client.currentScreen == null) {
                        ClientPlayNetworking.send(new AbilityPayload(i));
                    }
                }
            }
            while (revertKey.wasPressed()) {
                ClientPlayNetworking.send(new RevertPayload());
            }
        });
    }
}
