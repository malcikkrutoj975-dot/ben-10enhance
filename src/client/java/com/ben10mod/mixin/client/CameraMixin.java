package com.ben10mod.mixin.client;

import com.ben10mod.client.ClientFx;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Camera shake for big hits and explosions. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private float yaw;
    @Shadow
    private float pitch;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("TAIL"))
    private void ben10$shake(BlockView area, Entity focusedEntity, boolean thirdPerson, boolean inverseView,
                             float tickDelta, CallbackInfo ci) {
        float dx = ClientFx.shakeOffset();
        if (dx != 0.0f) {
            this.setRotation(this.yaw + dx, this.pitch + ClientFx.shakeOffset());
        }
    }
}
