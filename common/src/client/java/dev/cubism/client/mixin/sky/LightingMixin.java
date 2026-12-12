package dev.cubism.client.mixin.sky;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.cubism.client.SeamClient;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla lights entities and held items from two directions fixed in the level, both mostly from above. A crossing
 * turns the frame of the level by 90 degrees under the camera, which flipped that shading at once. On the cube the
 * lights turn with the up that the camera shows, see {@link SeamClient#lightFrame}.
 */
@Mixin(Lighting.class)
public abstract class LightingMixin {
	@WrapOperation(method = "setupLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setupLevelDiffuseLighting(Lorg/joml/Vector3f;Lorg/joml/Vector3f;)V"))
	private static void cubism$turnLevelLights(Vector3f light0, Vector3f light1, Operation<Void> original) {
		if (SeamClient.layout != null) {
			original.call(SeamClient.lightFrame.transform(light0, new Vector3f()), SeamClient.lightFrame.transform(light1, new Vector3f()));
		} else {
			original.call(light0, light1);
		}
	}
}
