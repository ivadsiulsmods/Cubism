package dev.cubism.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamCrossing;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A cart on its way across an edge moves along the gap there in place of the minecart physics (SeamCrossing.guideAcross).
 * Rail slopes pull along the turned gravity over a rounded edge (SeamCrossing.slopePull).
 */
@Mixin(AbstractMinecart.class)
public abstract class AbstractMinecartMixin {
	/** Less than this part of a tick left on arrival is not worth a run of the physics, which scales the speed by its inverse. */
	@Unique private static final double MIN_REST = 0.25;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;moveAlongTrack(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"))
	private void cubism$guideAlongTrack(AbstractMinecart cart, BlockPos pos, BlockState state, Operation<Void> original) {
		this.cubism$guide(() -> original.call(cart, pos, state));
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;comeOffTrack()V"))
	private void cubism$guideOffTrack(AbstractMinecart cart, Operation<Void> original) {
		this.cubism$guide(() -> original.call(cart));
	}

	@Unique
	private void cubism$guide(Runnable physics) {
		AbstractMinecart self = (AbstractMinecart) (Object) this;
		double rest = SeamCrossing.guideAcross(self);
		if (rest < 0.0) {
			physics.run();
		} else if (rest >= MIN_REST) {
			// The rest of the tick goes along the rail at the part of the speed that is left, which then comes back.
			self.setDeltaMovement(self.getDeltaMovement().scale(rest));
			physics.run();
			self.setDeltaMovement(self.getDeltaMovement().scale(1.0 / rest));
		}
	}

	@ModifyExpressionValue(method = "moveAlongTrack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/AbstractMinecart;getSlopeAdjustment()D"))
	private double cubism$noStraightSlide(double slideSpeed) {
		return this.cubism$turned() ? 0.0 : slideSpeed;
	}

	/**
	 * Vanilla also speeds a cart up by the drop of its storage height after a move. The rails across a cut corner drop
	 * toward the seam in the storage of both faces, so a cart sped up toward the seam and slowed down away from it,
	 * against the slope of {@link SeamCrossing#slopePull}.
	 */
	@ModifyConstant(method = "moveAlongTrack", require = 1, constant = @Constant(doubleValue = 0.05))
	private double cubism$noStraightDrop(double rate) {
		return this.cubism$turned() ? 0.0 : rate;
	}

	@Unique
	private boolean cubism$turned() {
		AbstractMinecart self = (AbstractMinecart) (Object) this;
		SeamLayout layout = SeamLayout.of(self.level());
		if (layout == null) {
			return false;
		}
		Vec3 center = self.getBoundingBox().getCenter();
		return layout.gravity.airGravity(center.x, center.y, center.z) != null;
	}

	/** Before vanilla reads the speed: it keeps the speed in a local and sets it back after the slope. */
	@Inject(method = "moveAlongTrack", at = @At("HEAD"))
	private void cubism$turnedSlide(BlockPos pos, BlockState state, CallbackInfo ci) {
		AbstractMinecart self = (AbstractMinecart) (Object) this;
		if (!(state.getBlock() instanceof BaseRailBlock rail)) {
			return;
		}
		double slide = self.getSlopeAdjustment();
		Vec3 pull = SeamCrossing.slopePull(self, state.getValue(rail.getShapeProperty()), self.isInWater() ? slide * 0.2 : slide);
		if (pull != null) {
			self.setDeltaMovement(self.getDeltaMovement().add(pull));
		}
	}
}
