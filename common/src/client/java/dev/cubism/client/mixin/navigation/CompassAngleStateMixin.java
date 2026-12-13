package dev.cubism.client.mixin.navigation;

import dev.cubism.client.SeamClient;
import dev.cubism.cube.SeamLayout;
import dev.cubism.cube.SeamPaths;
import net.minecraft.client.renderer.item.CompassItemPropertyFunction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A compass points the way over the edges to a target on another face, as the straight line in the unfolded plane. */
// Above Sable, which overwrites getAngleFromEntityToPos
@Mixin(value = CompassItemPropertyFunction.class, priority = 1100)
public abstract class CompassAngleStateMixin {
	@ModifyVariable(method = "getAngleFromEntityToPos", at = @At("STORE"), ordinal = 0)
	private Vec3 cubism$unfoldTarget(Vec3 target, Entity owner) {
		SeamLayout layout = SeamClient.layout;
		return layout == null ? target : SeamPaths.aim(layout, owner.position(), target);
	}
}
