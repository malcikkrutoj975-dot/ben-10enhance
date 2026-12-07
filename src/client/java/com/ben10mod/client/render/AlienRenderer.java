package com.ben10mod.client.render;

import com.ben10mod.entity.AlienEntity;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class AlienRenderer extends GeoEntityRenderer<AlienEntity> {
    public AlienRenderer(EntityRendererFactory.Context context) {
        super(context, new AlienModel());
        this.shadowRadius = 0.45f;
        // Bright parts of the texture (lava, eyes, visor, crystals) glow in the dark: textures/entity/<id>_glowmask.png
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    public void render(AlienEntity entity, float entityYaw, float partialTick, MatrixStack poseStack,
                       VertexConsumerProvider bufferSource, int packedLight) {
        // In first person the camera sits inside our own alien: don't draw it (vanilla hides your body too).
        MinecraftClient client = MinecraftClient.getInstance();
        UUID owner = entity.getOwnerUuid();
        if (client.player != null && owner != null && owner.equals(client.player.getUuid())
                && client.options.getPerspective().isFirstPerson()) {
            return;
        }

        float scale = entity.getAlien().scale();
        poseStack.push();
        poseStack.scale(scale, scale, scale);
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        poseStack.pop();
    }
}
