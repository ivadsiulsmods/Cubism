package dev.cubism.mixin.mob;

import dev.cubism.cube.SeamLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GroundPathNavigation.class)
public abstract class GroundPathNavigationMixin extends PathNavigation {
	protected GroundPathNavigationMixin(Mob mob, Level level) {
		super(mob, level);
	}

	/**
	 * A target across a seam lies outside the wedge of the mob, where storage is cleared air. The vanilla search for
	 * the surface finds no block in that column and returns the top of the world, so the mob climbs as high as it can.
	 * The target is an entity position, which is already at the surface.
	 */
	@Inject(method = "createPath(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"), cancellable = true)
	private void cubism$keepTargetAcrossSeam(BlockPos pos, int accuracy, CallbackInfoReturnable<Path> cir) {
		SeamLayout layout = SeamLayout.of(this.level);
		if (layout != null && !layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) {
			cir.setReturnValue(super.createPath(pos, accuracy));
		}
	}
}
