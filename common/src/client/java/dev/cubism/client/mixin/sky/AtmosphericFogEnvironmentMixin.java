package dev.cubism.client.mixin.sky;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.client.render.CubeSky;
import net.minecraft.client.renderer.FogRenderer;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla tints the fog with the sunrise color when the camera looks toward the sun. On the cube the air shader of
 * {@link CubeSky} draws that glow over each part of the air, so the fog of vanilla gets none.
 */
@Mixin(FogRenderer.class)
public abstract class AtmosphericFogEnvironmentMixin {
	@WrapOperation(method = "setupColor", at = @At(value = "INVOKE", target = "Lorg/joml/Vector3f;dot(Lorg/joml/Vector3fc;)F"))
	private static float cubism$noSunriseTint(Vector3f forward, Vector3fc toSun, Operation<Float> original) {
		return CubeSky.active() ? 0.0F : original.call(forward, toSun);
	}
}
