package com.ben10mod.client.render;

import com.ben10mod.client.ClientState;
import com.ben10mod.registry.ModItems;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RotationAxis;

/**
 * Draws the 3D Omnitrix item model on the player's left wrist.
 * If it sits a bit wrong on your skin type, tweak the constants below.
 */
public class OmnitrixFeatureRenderer
        extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {

    // Position relative to the shoulder pivot of the left arm, in blocks (y grows DOWN here).
    private static final float OFFSET_X = 0.0625f;
    private static final float OFFSET_Y = 0.46f;
    private static final float OFFSET_Z = 0.0f;
    // Size of the watch. 1.0 = the model is drawn at real item-model size (arm is 4 px thick).
    private static final float SCALE = 1.0f;
    // Which way the dial faces (degrees around the vertical axis).
    private static final float DIAL_ROTATION = 90.0f;

    private ItemStack stack;

    public OmnitrixFeatureRenderer(
            FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                       AbstractClientPlayerEntity player, float limbAngle, float limbDistance, float tickDelta,
                       float animationProgress, float headYaw, float headPitch) {
        if (player.isInvisible() || !ClientState.isWorn(player.getId())) {
            return;
        }
        if (stack == null) {
            stack = new ItemStack(ModItems.OMNITRIX);
        }

        matrices.push();
        this.getContextModel().leftArm.rotate(matrices);
        matrices.translate(OFFSET_X, OFFSET_Y, OFFSET_Z);
        // The entity matrix is flipped upside down, flip the item back up (X180),
        // then turn the dial (item front = +Z) towards the outside of the arm.
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(180.0f));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(DIAL_ROTATION));
        matrices.scale(SCALE, SCALE, SCALE);

        MinecraftClient.getInstance().getItemRenderer().renderItem(
                stack, ModelTransformationMode.NONE, light, OverlayTexture.DEFAULT_UV,
                matrices, vertexConsumers, player.getWorld(), player.getId());
        matrices.pop();
    }
}
