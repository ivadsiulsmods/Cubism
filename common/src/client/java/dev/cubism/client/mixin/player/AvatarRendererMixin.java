package dev.cubism.client.mixin.player;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cubism.client.CubeFlight;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The camera of the local player shows the air frame of {@link CubeFlight} near an edge, in flight and on the ground.
 * The model stood upright in the face frame instead, so it tilted against the view near an edge, and at a crossing it
 * jumped from the frame of one face to the frame of the next. The model now stands in the air frame, which turns with
 * the surface and has no step at an edge. The angles of the pose are taken in the air frame, and the model turns into
 * it about its center in flight and about its feet on the ground.
 */
@Mixin(PlayerRenderer.class)
public abstract class AvatarRendererMixin {
	/** Whether the glide of the local player near an edge banks in the air frame. Render thread only. */
	@Unique
	private boolean cubism$banked;

	/** The bank of the glide in the air frame, in radians. */
	@Unique
	private float cubism$bank;

	@ModifyReturnValue(method = "getRenderOffset(Lnet/minecraft/client/player/AbstractClientPlayer;F)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"))
	private Vec3 cubism$seatShift(Vec3 offset, AbstractClientPlayer entity, float partialTicks) {
		if (!(entity instanceof LocalPlayer player)) {
			return offset;
		}
		Vec3 seat = CubeFlight.seatShift(player, partialTicks);
		return seat == null ? offset : offset.add(seat);
	}

	@Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V", at = @At("HEAD"))
	private void cubism$bankInAirFrame(AbstractClientPlayer entity, PoseStack poseStack, float bob, float yBodyRot, float partialTick, float scale, CallbackInfo ci) {
		this.cubism$banked = false;
		if (!(entity instanceof LocalPlayer player)) {
			return;
		}
		Quaternionf air = CubeFlight.viewFrame(player, partialTick);
		if (CubeFlight.isIdentity(air)) {
			return;
		}
		// The bank of the glide compares the flight with the look across the horizontal of the air frame.
		Quaternionf toAir = new Quaternionf(air).conjugate();
		Vec3 look = cubism$turn(toAir, entity.getViewVector(partialTick));
		Vec3 movement = cubism$turn(toAir, entity.getDeltaMovementLerped(partialTick));
		this.cubism$banked = true;
		if (movement.horizontalDistanceSqr() > 1.0E-5F && look.horizontalDistanceSqr() > 1.0E-5F) {
			double dot = new Vec3(movement.x, 0.0, movement.z).normalize().dot(new Vec3(look.x, 0.0, look.z).normalize());
			double sign = movement.x * look.z - movement.z * look.x;
			this.cubism$bank = (float) (Math.signum(sign) * Math.acos(Math.min(1.0, Math.abs(dot))));
		} else {
			this.cubism$bank = 0.0F;
		}
	}

	@ModifyArg(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/math/Axis;rotation(F)Lorg/joml/Quaternionf;"), index = 0)
	private float cubism$glideBank(float angle) {
		return this.cubism$banked ? this.cubism$bank : angle;
	}

	@Unique
	private static Vec3 cubism$turn(Quaternionf q, Vec3 v) {
		Vector3f turned = q.transform(new Vector3f((float) v.x, (float) v.y, (float) v.z));
		return new Vec3(turned.x, turned.y, turned.z);
	}
}
