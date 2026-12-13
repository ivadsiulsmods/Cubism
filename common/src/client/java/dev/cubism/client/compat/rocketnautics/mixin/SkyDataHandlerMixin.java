package dev.cubism.client.compat.rocketnautics.mixin;

import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.SkyDataHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cosmonautics reads the camera Y plus this offset as the altitude over a flat planet. Over Y 1000 it darkens the sky,
 * hides the sun and draws its flat map of the planet under the camera. On a cube, Y is a storage height and the space
 * region draws the cube itself, so the camera never counts as high.
 */
@Mixin(value = SkyDataHandler.class, remap = false)
public abstract class SkyDataHandlerMixin {
	private static final double CUBE_OFFSET = -1.0E9;

	@Inject(method = "getHeightOffsetForLevel", at = @At("HEAD"), cancellable = true)
	private static void cubism$groundOnCube(ResourceKey<Level> dimension, CallbackInfoReturnable<Double> cir) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != null && level.dimension() == dimension && CosmonauticsPlanet.layout(level) != null) {
			cir.setReturnValue(CUBE_OFFSET);
		}
	}
}
