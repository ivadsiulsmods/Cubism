package dev.cubism.compat.sable.mixin;

import dev.cubism.compat.sable.SableSeams;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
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
	@Shadow
	@Final
	private Pose3d storagePose;

	@Inject(
		method = "updatePose(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;)V",
		at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/sublevel/ServerSubLevel;logicalPose()Ldev/ryanhcode/sable/companion/math/Pose3d;")
	)
	private void cubism$crossSeam(@Coerce PhysicsPipelineBody subLevel, CallbackInfo ci) {
		// Sable ships without local variable tables, so the pose is read from the field the locals point into
		SableSeams.crossIfNeeded(this.level, this.pipeline, subLevel, this.storagePose.position(), this.storagePose.orientation());
		SableSeams.recordPosition(subLevel, this.storagePose.position());
	}
}
