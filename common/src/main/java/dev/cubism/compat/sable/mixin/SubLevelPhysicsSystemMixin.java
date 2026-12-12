package dev.cubism.compat.sable.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.sable.SableSeams;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Crosses Sable physics sub-levels over cube seams and into/out of space as their poses update. */
@Mixin(value = SubLevelPhysicsSystem.class, remap = false)
public abstract class SubLevelPhysicsSystemMixin {
	@Shadow
	private PhysicsPipeline pipeline;
	@Shadow
	private ServerLevel level;

	@Inject(
		method = "updatePose(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;)V",
		at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/sublevel/ServerSubLevel;logicalPose()Ldev/ryanhcode/sable/companion/math/Pose3d;")
	)
	private void cubism$crossSeam(
		@Coerce PhysicsPipelineBody subLevel, CallbackInfo ci,
		@Local(ordinal = 0) Vector3d pos, @Local(ordinal = 0) Quaterniond rot
	) {
		SableSeams.crossIfNeeded(this.level, this.pipeline, subLevel, pos, rot);
		SableSeams.recordPosition(subLevel, pos);
	}
}
