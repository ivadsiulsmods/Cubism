package dev.cubism.client.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cubism.client.CubeFlight;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Near an edge the model of the local player stands in its view frame (see {@code AvatarRendererMixin}), and the mount
 * under it stood upright in the face frame, so the rider leaned off a level horse. The mount turns into the same frame
 * about its feet, and {@link CubeFlight#seatShift} moves the rider and the camera with the saddle.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
	/** The pose of the entity that is rendered now, or null when it keeps the pose of vanilla. Render thread only. */
	@Unique
	private Pose cubism$pose;

	/** The frame that the entity stands in, how far its body is in flight, and the angles of its body, head and pitch. */
	@Unique
	private record Pose(Quaternionf frame, float flight, float body, float head, float pitch) {}

	@Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"))
	private void cubism$poseInViewFrame(LivingEntity entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci, @Share("cubismPose") LocalRef<Pose> previous) {
		// Render can recurse for passengers, so the pose of the outer render comes back when the inner one ends.
		previous.set(this.cubism$pose);
		this.cubism$pose = cubism$poseOf(entity, partialTicks);
	}

	@Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("RETURN"))
	private void cubism$restorePose(LivingEntity entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci, @Share("cubismPose") LocalRef<Pose> previous) {
		this.cubism$pose = previous.get();
	}

	@ModifyExpressionValue(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;rotLerp(FFF)F", ordinal = 0))
	private float cubism$bodyYaw(float original) {
		return this.cubism$pose == null ? original : this.cubism$pose.body();
	}

	@ModifyExpressionValue(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;rotLerp(FFF)F", ordinal = 1))
	private float cubism$headYaw(float original) {
		return this.cubism$pose == null ? original : this.cubism$pose.head();
	}

	@ModifyExpressionValue(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;rotLerp(FFF)F", ordinal = 2))
	private float cubism$riderBodyYaw(float original) {
		// A rider keeps its own yaw relative to its head, not the yaw of the saddle.
		return this.cubism$pose == null ? original : this.cubism$pose.body();
	}

	@ModifyExpressionValue(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F", ordinal = 0))
	private float cubism$pitch(float original) {
		return this.cubism$pose == null ? original : this.cubism$pose.pitch();
	}

	@Inject(method = "setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V", at = @At("HEAD"))
	private void cubism$turnIntoViewFrame(LivingEntity entity, PoseStack poseStack, float bob, float yBodyRot, float partialTick, float scale, CallbackInfo ci) {
		Pose pose = this.cubism$pose;
		if (pose == null) {
			return;
		}
		// The pose is already scaled, so the center is in model units. In flight the body turns about its center. On
		// the ground it turns about the feet, which stand on the surface.
		float center = entity.getBbHeight() / 2.0F / scale;
		poseStack.rotateAround(pose.frame(), 0.0F, center * pose.flight(), 0.0F);
	}

	@Unique
	@Nullable
	private static Pose cubism$poseOf(LivingEntity entity, float partialTicks) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return null;
		}
		if (entity == player) {
			Quaternionf air = CubeFlight.viewFrame(player, partialTicks);
			if (CubeFlight.isIdentity(air)) {
				return null;
			}
			// In space the body floats, and its box stays upright in the cube frame while the view frame turns with the
			// planet, so it turns about its center, as in flight, or the feet would swing off the box.
			SeamLayout layout = SeamLayout.of(player.level());
			boolean floating = layout != null && SeamInteraction.regionFace(layout, player.getX(), player.getZ()) == SeamLayout.SPACE;
			float flight = floating ? 1.0F : CubeFlight.flightWeight(partialTicks);
			float bodyRot = Mth.rotLerp(partialTicks, entity.yBodyRotO, entity.yBodyRot);
			float headRot = Mth.rotLerp(partialTicks, entity.yHeadRotO, entity.yHeadRot);
			// The look of this frame. The head yaw follows it a tick late, and close to straight down in a tilted frame the
			// yaw turns far for a small turn of the look, so the late yaw with the pitch of this frame jerked the model.
			float[] head = CubeFlight.anglesIn(air, player.getViewYRot(partialTicks), player.getViewXRot(partialTicks));
			// The body keeps its yaw relative to the head. Its own direction turned into the air frame would point off the
			// look, because the horizontal of the face is not the horizontal of the air frame. In a glide, vanilla turns the
			// body toward the horizontal flight of the face frame, which next to an edge points away from the look, and
			// after a crossing the body takes seconds to turn back. The bank of the glide already shows the flight, so the
			// body follows the head there.
			float body = entity.isFallFlying() ? head[0] : head[0] + Mth.wrapDegrees(bodyRot - headRot);
			return new Pose(air, flight, body, head[0], head[1]);
		}
		if (player.getVehicle() == entity) {
			Quaternionf frame = CubeFlight.viewFrame(player, partialTicks);
			if (CubeFlight.isIdentity(frame)) {
				return null;
			}
			float bodyRot = Mth.rotLerp(partialTicks, entity.yBodyRotO, entity.yBodyRot);
			float headRot = Mth.rotLerp(partialTicks, entity.yHeadRotO, entity.yHeadRot);
			float pitch = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
			// The yaw of the body is taken in the frame, so that the mount faces the way its rider faces.
			return new Pose(frame, 0.0F, CubeFlight.anglesIn(frame, bodyRot, 0.0F)[0], headRot, pitch);
		}
		return null;
	}
}
