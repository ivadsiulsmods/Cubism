package dev.cubism.compat.rocketnautics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.physics.SpaceTransitionHandler;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Rotation;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Sets the heights at which ships move between the faces of a Cubism overworld and deep space. */
@Mixin(value = SpaceTransitionHandler.class, remap = false)
public abstract class SpaceTransitionHandlerMixin {
	@WrapOperation(
		method = "initInstance",
		at = @At(
			value = "INVOKE",
			target = "Ldev/devce/rocketnautics/api/orbit/DeepSpaceHelper;localPositionToGlobalPositionAndRotation(Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lnet/minecraft/world/level/Level;Ldev/devce/rocketnautics/content/orbit/universe/CubePlanet;Ldev/devce/rocketnautics/shaded/orekit/time/AbsoluteDate;)Lit/unimi/dsi/fastutil/Pair;"
		)
	)
	private static Pair<TimeStampedPVCoordinates, Rotation> cubism$startOverFace(
		Vector3dc position,
		Vector3dc velocity,
		Level level,
		CubePlanet planet,
		AbsoluteDate date,
		Operation<Pair<TimeStampedPVCoordinates, Rotation>> original
	) {
		if (CosmonauticsPlanet.layout(level) != null) {
			position = new Vector3d(position).sub(0.0, SpaceTransitionHandler.TRANSITION_SAFE_OFFSET - CosmonauticsPlanet.START_OFFSET, 0.0);
		}
		return original.call(position, velocity, level, planet, date);
	}

	/** Keeps the arrival height that {@link CosmonauticsPlanet#toFace} chose on a face, in place of the transfer height less 1000. */
	@WrapOperation(
		method = "exitDeepSpace",
		at = @At(value = "INVOKE", target = "Lorg/joml/Vector3d;setComponent(ID)Lorg/joml/Vector3d;")
	)
	private static Vector3d cubism$keepArrivalHeight(
		Vector3d position,
		int component,
		double value,
		Operation<Vector3d> original,
		@Local(argsOnly = true) MinecraftServer server,
		@Local(argsOnly = true) CubePlanet destination
	) {
		ServerLevel level = destination.linkedDimension() == null ? null : server.getLevel(destination.linkedDimension().key());
		if (level != null && CosmonauticsPlanet.layout(level) != null) {
			return position;
		}
		return original.call(position, component, value);
	}
}
