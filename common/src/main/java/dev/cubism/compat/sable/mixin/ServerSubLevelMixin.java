package dev.cubism.compat.sable.mixin;

import dev.cubism.compat.sable.SableSeams;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies Cubism's radial space gravity to Sable physics bodies in the space region. */
@Mixin(targets = "dev.ryanhcode.sable.sublevel.ServerSubLevel", remap = false)
public abstract class ServerSubLevelMixin {
	@Inject(
		method = "prePhysicsTick(Ldev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem;Ldev/ryanhcode/sable/api/physics/handle/RigidBodyHandle;D)V",
		at = @At("TAIL")
	)
	private void cubism$spaceGravity(SubLevelPhysicsSystem physicsSystem, RigidBodyHandle body, double dt, CallbackInfo ci) {
		SableSeams.applySpaceGravity(physicsSystem.getLevel(), (PhysicsPipelineBody) (Object) this, body, dt);
	}
}
