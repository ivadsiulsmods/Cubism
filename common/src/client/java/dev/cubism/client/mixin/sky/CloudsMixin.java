package dev.cubism.client.mixin.sky;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cubism.client.SeamClient;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The flat cloud layer of vanilla lies over the camera face only and would cut through the sky over the other faces. */
@Mixin(LevelRenderer.class)
public abstract class CloudsMixin {
	@Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
	private void cubism$noFlatClouds(
		PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, double camX, double camY, double camZ, CallbackInfo ci
	) {
		if (SeamClient.layout != null) {
			ci.cancel();
		}
	}
}
