package dev.cubism.client.compat.rocketnautics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cubism.client.compat.rocketnautics.CosmonauticsSky;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.frames.Frame;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import net.minecraft.client.Camera;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cosmonautics turns the solar system with the camera for every dimension except the overworld, which it treats as
 * flat. On a cube the overworld takes the same turn, draws its six faces and scaled clouds, and keeps deep-space sky
 * rendering active even when a creative player flies past the instance box boundary.
 */
@Mixin(value = DeepSpaceHandler.class, remap = false)
public abstract class DeepSpaceHandlerMixin {
	/** Keeps deep-space planets, stars and shaders rendering even if the camera leaves the instance box. */
	@WrapOperation(
		method = "onRenderLevelStage",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/AABB;contains(Lnet/minecraft/world/phys/Vec3;)Z")
	)
	private static boolean cubism$alwaysRenderDeepSpaceSky(AABB box, Vec3 pos, Operation<Boolean> original) {
		return true;
	}

	@WrapOperation(
		method = "renderUniverseForLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;dimension()Lnet/minecraft/resources/ResourceKey;",
			ordinal = 1
		)
	)
	private static ResourceKey<Level> cubism$turnOnCube(Level level, Operation<ResourceKey<Level>> original) {
		return CosmonauticsPlanet.layout(level) != null ? null : original.call(level);
	}

	/** The sun of Cosmonautics stands where the sun of Cubism lights the camera face, see {@link CosmonauticsSky#sunAlignment}. */
	@WrapOperation(
		method = "renderUniverseForLevel",
		at = @At(
			value = "INVOKE",
			target = "Ldev/devce/rocketnautics/client/DeepSpaceHandler;renderUniverse(Ldev/devce/rocketnautics/content/orbit/universe/CubePlanet;Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Quaternionf;FFLdev/devce/rocketnautics/shaded/orekit/time/AbsoluteDate;Ldev/devce/rocketnautics/shaded/hipparchus/geometry/euclidean/threed/Vector3D;Ldev/devce/rocketnautics/shaded/orekit/frames/Frame;Lnet/minecraft/client/Camera;)V"
		)
	)
	private static void cubism$alignSun(
		CubePlanet planet, PoseStack poseStack, @Nullable Quaternionf rotation, float deltaTick, float partialTick, AbsoluteDate date,
		Vector3D position, Frame frame, Camera camera, Operation<Void> original, @Local(argsOnly = true) Level level, @Local(argsOnly = true) Vec3 camPosition
	) {
		Quaternionf alignment = CosmonauticsSky.sunAlignment(level, planet, date, camPosition);
		if (alignment != null) {
			poseStack.mulPose(alignment);
		}
		original.call(planet, poseStack, rotation, deltaTick, partialTick, date, position, frame, camera);
	}

	/** The planet of a Cubism overworld shows each of its faces, see {@link CosmonauticsPlanet#atlasStorage}. */
	@WrapOperation(
		method = "renderPlanet",
		at = @At(
			value = "INVOKE",
			target = "Ldev/devce/rocketnautics/client/DeepSpaceHandler;renderCubeOrSphere(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;FFFFFFFZ)V",
			ordinal = 0
		)
	)
	private static void cubism$facesOfCube(
		VertexConsumer builder, Matrix4f matrix, float size, float uOffset, float vOffset, float r, float g, float b, float a, boolean sphere,
		Operation<Void> original, @Local(argsOnly = true) CubePlanet planet
	) {
		if (CosmonauticsSky.isCube(planet)) {
			CosmonauticsSky.renderCube(builder, matrix, size, r, g, b, a, sphere);
		} else {
			original.call(builder, matrix, size, uOffset, vOffset, r, g, b, a, sphere);
		}
	}

	/** Keeps the cloud shadow shell tucked close to a small cube planet instead of jutting past its sides. */
	@WrapOperation(
		method = "renderPlanet",
		at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;translate(FFF)Lorg/joml/Matrix4f;")
	)
	private static Matrix4f cubism$tuckCloudShadow(
		Matrix4f matrix, float x, float y, float z, Operation<Matrix4f> original, @Local(argsOnly = true) CubePlanet planet
	) {
		if (CosmonauticsSky.isCube(planet)) {
			return original.call(matrix, x * 0.2F, y, z);
		}
		return original.call(matrix, x, y, z);
	}

	/** Scales the cloud texture on a Cubism overworld planet proportionally to its radius. */
	@WrapOperation(
		method = "renderPlanet",
		at = {
			@At(
				value = "INVOKE",
				target = "Ldev/devce/rocketnautics/client/DeepSpaceHandler;renderCubeOrSphere(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;FFFFFFFZ)V",
				ordinal = 2
			),
			@At(
				value = "INVOKE",
				target = "Ldev/devce/rocketnautics/client/DeepSpaceHandler;renderCubeOrSphere(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;FFFFFFFZ)V",
				ordinal = 3
			),
			@At(
				value = "INVOKE",
				target = "Ldev/devce/rocketnautics/client/DeepSpaceHandler;renderCubeOrSphere(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;FFFFFFFZ)V",
				ordinal = 4
			)
		}
	)
	private static void cubism$scaledClouds(
		VertexConsumer builder, Matrix4f matrix, float size, float uOffset, float vOffset, float r, float g, float b, float a, boolean sphere,
		Operation<Void> original, @Local(argsOnly = true) CubePlanet planet
	) {
		if (CosmonauticsSky.isCube(planet)) {
			CosmonauticsSky.renderScaledClouds(builder, matrix, size, uOffset, vOffset, r, g, b, a, sphere, planet.radius());
		} else {
			original.call(builder, matrix, size, uOffset, vOffset, r, g, b, a, sphere);
		}
	}
}
