package dev.cubism.client.mixin.sky;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cubism.client.SeamClient;
import dev.cubism.client.render.CubeClouds;
import dev.cubism.cube.SeamLayout;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The flat cloud layer of vanilla lies over the camera face only and would cut through the sky over the other faces. The
 * cube draws a layer over each face instead, see {@link CubeClouds}.
 */
@Mixin(LevelRenderer.class)
public abstract class CloudsMixin {
	@Shadow
	private @Nullable ClientLevel level;
	@Shadow
	private int ticks;

	@Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
	private void cubism$cubeClouds(
		PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, double camX, double camY, double camZ, CallbackInfo ci
	) {
		SeamLayout layout = SeamClient.layout;
		if (layout != null && this.level != null) {
			CubeClouds.render(this.level, layout, this.ticks, poseStack, frustumMatrix, projectionMatrix, partialTick, camX, camY, camZ);
			ci.cancel();
		}
	}
}
