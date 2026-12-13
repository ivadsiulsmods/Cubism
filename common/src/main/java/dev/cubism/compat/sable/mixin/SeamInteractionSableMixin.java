package dev.cubism.compat.sable.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The seam raycast of the crosshair, items and line of sight also hits Sable sub-levels, as Sable's raycast does. */
@Mixin(value = SeamInteraction.class, remap = false)
public abstract class SeamInteractionSableMixin {
	@ModifyReturnValue(method = "clip", at = @At("RETURN"))
	private static BlockHitResult cubism$hitSubLevels(BlockHitResult hit, Level level, SeamLayout layout, ClipContext context) {
		return SableSeams.withSubLevels(level, context, hit);
	}
}
