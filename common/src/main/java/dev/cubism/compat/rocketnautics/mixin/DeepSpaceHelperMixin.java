package dev.cubism.compat.rocketnautics.mixin;

import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.cubism.cube.SeamLayout;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Rotation;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Maps positions between a Cubism overworld and deep space through the faces of the cube. Cosmonautics maps a flat
 * world onto one face of its planet.
 */
@Mixin(value = DeepSpaceHelper.class, remap = false)
public abstract class DeepSpaceHelperMixin {
	@Inject(method = "localPositionToGlobalPositionAndRotation", at = @At("HEAD"), cancellable = true)
	private static void cubism$fromFace(
		Vector3dc position,
		@Nullable Vector3dc velocity,
		Level level,
		CubePlanet planet,
		AbsoluteDate date,
		CallbackInfoReturnable<Pair<TimeStampedPVCoordinates, Rotation>> cir
	) {
		SeamLayout layout = CosmonauticsPlanet.layout(level);
		if (layout != null) {
			cir.setReturnValue(CosmonauticsPlanet.toGlobal(layout, position, velocity, planet, date));
		}
	}

	@Inject(method = "globalPositionToLocalPositionAndRotation", at = @At("HEAD"), cancellable = true)
	private static void cubism$toFace(
		TimeStampedPVCoordinates coordinates,
		CubePlanet planet,
		Level level,
		CallbackInfoReturnable<Pair<Vector3d, Quaterniond>> cir
	) {
		SeamLayout layout = CosmonauticsPlanet.layout(level);
		if (layout != null) {
			cir.setReturnValue(CosmonauticsPlanet.toFace(layout, coordinates, planet, level));
		}
	}
}
