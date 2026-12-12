package dev.cubism.client.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.client.CrossingCarts;
import net.minecraft.client.renderer.entity.MinecartRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Vanilla finds the place and tilt of a drawn cart on its rail in {@code render}. The pose is found once at the start,
 * with the changes of {@link CrossingCarts#pose}, and the rail reads and the tilt of vanilla take it from there.
 */
@Mixin(MinecartRenderer.class)
public abstract class MinecartRendererMixin<T extends AbstractMinecart> {
	@Unique
	private final CrossingCarts.RailPose cubism$pose = new CrossingCarts.RailPose();
	@Unique
	private boolean cubism$posed;

	@ModifyVariable(method = "render(Lnet/minecraft/world/entity/vehicle/AbstractMinecart;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float cubism$poseCrossingCart(float entityYaw, @Local(argsOnly = true) T cart, @Local(argsOnly = true, ordinal = 1) float partialTicks) {
		double x = Mth.lerp(partialTicks, cart.xOld, cart.getX());
		double y = Mth.lerp(partialTicks, cart.yOld, cart.getY());
		double z = Mth.lerp(partialTicks, cart.zOld, cart.getZ());
		CrossingCarts.RailPose pose = this.cubism$pose;
		pose.posOnRail = cart.getPos(x, y, z);
		pose.frontPos = pose.posOnRail == null ? null : cart.getPosOffs(x, y, z, 0.3F);
		pose.backPos = pose.posOnRail == null ? null : cart.getPosOffs(x, y, z, -0.3F);
		if (pose.posOnRail != null) {
			pose.frontPos = pose.frontPos == null ? pose.posOnRail : pose.frontPos;
			pose.backPos = pose.backPos == null ? pose.posOnRail : pose.backPos;
		}
		pose.yRot = Float.NaN;
		pose.xRot = Float.NaN;
		CrossingCarts.pose(cart, pose, x, y, z);
		this.cubism$posed = !Float.isNaN(pose.yRot);
		return this.cubism$posed ? pose.yRot : entityYaw;
	}

	@WrapOperation(method = "render(Lnet/minecraft/world/entity/vehicle/AbstractMinecart;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;getPos(DDD)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 cubism$posOnRail(AbstractMinecart cart, double x, double y, double z, Operation<Vec3> original) {
		return this.cubism$pose.posOnRail;
	}

	@WrapOperation(method = "render(Lnet/minecraft/world/entity/vehicle/AbstractMinecart;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;getPosOffs(DDDD)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 cubism$railAheadAndBehind(AbstractMinecart cart, double x, double y, double z, double offset, Operation<Vec3> original) {
		return offset > 0.0 ? this.cubism$pose.frontPos : this.cubism$pose.backPos;
	}

	@WrapOperation(method = "render(Lnet/minecraft/world/entity/vehicle/AbstractMinecart;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F"))
	private float cubism$crossingPitch(float delta, float start, float end, Operation<Float> original) {
		return this.cubism$posed ? this.cubism$pose.xRot : original.call(delta, start, end);
	}
}
