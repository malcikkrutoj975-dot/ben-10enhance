package com.ben10mod.mixin.client;

import com.ben10mod.morph.MorphTracker;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the human arm in first person while you are an alien. */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
    @Inject(method = "renderRightArm", at = @At("HEAD"), cancellable = true)
    private void ben10$hideRightArm(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                    AbstractClientPlayerEntity player, CallbackInfo ci) {
        if (MorphTracker.isMorphed(player)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderLeftArm", at = @At("HEAD"), cancellable = true)
    private void ben10$hideLeftArm(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                   AbstractClientPlayerEntity player, CallbackInfo ci) {
        if (MorphTracker.isMorphed(player)) {
            ci.cancel();
        }
    }
}
