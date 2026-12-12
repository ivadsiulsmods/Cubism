package dev.cubism.client.mixin.sky;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.cube.SeamLayout;
import dev.cubism.client.render.CubeSky;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Vanilla fades the fog color to black as the camera goes below the bottom of the world. A locked fall (Steadfast)
 * keeps the storage frame of its face, so it passes that depth while it is still beside another face of the cube.
 * The cube has no void under it, so the fade is off.
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@WrapOperation(method = "setupColor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMinBuildHeight()I"))
	private static int cubism$noVoidDarkness(ClientLevel level, Operation<Integer> original) {
		return SeamLayout.of(level) == null ? original.call(level) : Integer.MIN_VALUE / 2;
	}

	/**
	 * The fog of the air at the camera has no place in orbit: the air of the planet is the air shader of {@link CubeSky}
	 * and there is none between the camera and the terrain. The fog goes out with the same turn as the sky.
	 */
	@ModifyArg(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogStart(F)V"))
	private static float cubism$noFogStartInOrbit(float start) {
		float reach = cubism$fogReach();
		return reach > 0.0F ? Math.min(start * reach, FAR_FOG) : start;
	}

	@ModifyArg(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogEnd(F)V"))
	private static float cubism$noFogEndInOrbit(float end) {
		float reach = cubism$fogReach();
		return reach > 0.0F ? Math.min(end * reach, FAR_FOG * 2.0F) : end;
	}

	/** The factor that the fog distances grow by in orbit, or 0 where the fog keeps its distances. */
	private static float cubism$fogReach() {
		float orbit = CubeSky.orbit();
		// Rain and other weather thicken the fog over the whole cube, so it clears from the top of the stratosphere, faster than the sky turns.
		float clear = Math.max(Math.min(2.0F * orbit, 1.0F), CubeSky.fogClear());
		if (clear <= 0.0F || !CubeSky.active()) {
			return 0.0F;
		}
		// The distances grow without bound as the orbit weight goes to 1, so the fog thins out evenly. It is gone halfway into orbit: its distances are those of the biome under the camera.
		return 1.0F / Math.max(1.0F - clear, 1.0E-5F);
	}

	private static final float FAR_FOG = 1.0E6F;
}
