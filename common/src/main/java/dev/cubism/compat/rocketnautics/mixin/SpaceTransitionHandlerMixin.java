package dev.cubism.compat.rocketnautics.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.devce.rocketnautics.content.orbit.DeepSpaceInstance;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.physics.SpaceTransitionHandler;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Rotation;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Coordinates transitions between Cubism's local space region and Create Cosmonautics deep space so ships cross at
 * orbital altitude on every side of the cube, start right past the boundary at matching planet scale, and keep nearby
 * or standing players together with their ship.
 */
@Mixin(value = SpaceTransitionHandler.class, remap = false)
public abstract class SpaceTransitionHandlerMixin {
	private static final double PLAYER_CAPTURE_RANGE = 32.0;
	private static final double BOX_MARGIN = 6.0;

	/** Checks radial altitude above the cube surface instead of raw storage Y so every side of the cube enters deep space evenly. */
	@WrapOperation(
		method = "lambda$init$2",
		at = @At(value = "INVOKE", target = "Lorg/joml/Vector3d;y()D")
	)
	private static double cubism$radialTransitionAltitude(
		Vector3d position, Operation<Double> original, @Local(argsOnly = true) SubLevelPhysicsSystem physicsSystem
	) {
		SeamLayout layout = CosmonauticsPlanet.layout(physicsSystem.getLevel());
		return layout != null ? CosmonauticsPlanet.cubeSurfaceAltitude(layout, position) : original.call(position);
	}

	/** Captures standing players and players within 32 blocks (including across seams or holding a Physics Staff) with the ship. */
	@ModifyReturnValue(method = "lambda$init$0", at = @At("RETURN"))
	private static boolean cubism$captureNearbyPlayers(
		boolean captured, @Local(argsOnly = true) ServerSubLevel subLevel, @Local(argsOnly = true) ServerPlayer player
	) {
		if (captured) {
			return true;
		}
		if (Sable.HELPER.getTrackingSubLevel(player) == subLevel) {
			return true;
		}
		SeamLayout layout = CosmonauticsPlanet.layout(subLevel.getLevel());
		if (layout == null) {
			return false;
		}
		Vector3d subPos = subLevel.logicalPose().position();
		Vec3 playerPos = SeamInteraction.intoRegionOf(layout, player.position(), subPos.x, subPos.z);
		return subLevel.boundingBox().toMojang().inflate(PLAYER_CAPTURE_RANGE).contains(playerPos);
	}

	/**
	 * Keeps warped players inside the deep-space instance box right beside their ship and clears leftover motion so
	 * they do not spawn outside the box or drift away from the ship.
	 */
	@WrapOperation(
		method = "lambda$init$2",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V"
		)
	)
	private static void cubism$keepPlayerInInstance(
		ServerPlayer player,
		ServerLevel destination,
		double x,
		double y,
		double z,
		float yRot,
		float xRot,
		Operation<Void> original,
		@Local DeepSpaceInstance instance
	) {
		AABB box = instance.boundingBox();
		double margin = Math.min(BOX_MARGIN, box.getXsize() * 0.25);
		x = Mth.clamp(x, box.minX + margin, box.maxX - margin);
		y = Mth.clamp(y, box.minY + margin, box.maxY - margin);
		z = Mth.clamp(z, box.minZ + margin, box.maxZ - margin);
		original.call(player, destination, x, y, z, yRot, xRot);
		player.setDeltaMovement(Vec3.ZERO);
		player.hurtMarked = true;
	}

	/**
	 * Clears the ship's block-space linear velocity when entering deep space because {@code initInstance} already
	 * transferred it into the orbital {@code DeepSpacePosition}. Without this, the ship shoots toward the box wall
	 * while unseated players stay floating at the center.
	 */
	@WrapOperation(
		method = "lambda$init$2",
		at = @At(
			value = "INVOKE",
			target = "Ldev/egg/SubLevelWarper;WarpSubLevel(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Lnet/minecraft/world/level/Level;Lorg/joml/Vector3d;)I"
		)
	)
	private static int cubism$zeroLocalLinearVelocityOnEnter(
		ServerSubLevel subLevel,
		Level destination,
		Vector3d position,
		Operation<Integer> original
	) {
		if (CosmonauticsPlanet.layout(subLevel.getLevel()) != null
			&& SubLevelContainer.getContainer(subLevel.getLevel()) instanceof ServerSubLevelContainer container) {
			PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
			Vector3d angular = pipeline.getAngularVelocity(subLevel, new Vector3d());
			Quaterniondc turn = SpaceTransitionHandler.PREMUL_ROTATION;
			if (turn != null) {
				turn.transform(angular);
			}
			pipeline.resetVelocity(subLevel);
			pipeline.addLinearAndAngularVelocity(subLevel, new Vector3d(), angular);
		}
		return original.call(subLevel, destination, position);
	}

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
		SeamLayout layout = CosmonauticsPlanet.layout(level);
		if (layout != null) {
			// Undo Cosmonautics' flat +Y safe offset and nudge outward radially by a small margin instead
			Vector3d base = new Vector3d(position).sub(0.0, SpaceTransitionHandler.TRANSITION_SAFE_OFFSET, 0.0);
			position = CosmonauticsPlanet.radialNudge(layout, base, CosmonauticsPlanet.START_OFFSET);
		}
		return original.call(position, velocity, level, planet, date);
	}

	/** Keeps the arrival height that {@link CosmonauticsPlanet#toFace} chose in Cubism's space region. */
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

	/**
	 * The warp turns a ship with {@link SpaceTransitionHandler#PREMUL_ROTATION}, and the velocity of the ship turns with
	 * it, so the ship keeps moving the way it moved in deep space.
	 */
	@WrapOperation(
		method = "exitLoadedFromDeepSpace",
		at = @At(
			value = "INVOKE",
			target = "Ldev/egg/SubLevelWarper;WarpSubLevel(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Lnet/minecraft/world/level/Level;Lorg/joml/Vector3d;)I"
		)
	)
	private static int cubism$turnVelocity(
		ServerSubLevel subLevel,
		Level level,
		Vector3d position,
		Operation<Integer> original
	) {
		Quaterniondc turn = SpaceTransitionHandler.PREMUL_ROTATION;
		if (turn != null
			&& CosmonauticsPlanet.layout(level) != null
			&& SubLevelContainer.getContainer(subLevel.getLevel()) instanceof ServerSubLevelContainer container) {
			PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
			Vector3d linear = pipeline.getLinearVelocity(subLevel, new Vector3d());
			Vector3d angular = pipeline.getAngularVelocity(subLevel, new Vector3d());
			pipeline.addLinearAndAngularVelocity(
				subLevel,
				turn.transform(linear, new Vector3d()).sub(linear),
				turn.transform(angular, new Vector3d()).sub(angular)
			);
		}
		return original.call(subLevel, level, position);
	}
}
