package dev.cubism.mixin.worldgen;

import dev.cubism.cube.SeamLayout;
import dev.cubism.worldgen.structure.FeatureTransaction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.feature.stateproviders.DualNoiseProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.NoiseProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.NoiseThresholdProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The noise providers pick flowers by a 3D noise at the block, which they read at the cube position. The storage
 * position jumps at each edge, so the flower patches of two faces did not meet. These providers use the position only
 * for their noise.
 */
@Mixin({NoiseProvider.class, NoiseThresholdProvider.class, DualNoiseProvider.class})
public abstract class NoiseStateProviderMixin {
	@ModifyVariable(method = "getState", at = @At("HEAD"), argsOnly = true)
	private BlockPos cubism$cubePosition(BlockPos pos) {
		SeamLayout layout = FeatureTransaction.currentLayout();
		if (layout == null || !layout.inRegion(pos.getX(), pos.getZ())) {
			return pos;
		}
		int[] cube = new int[3];
		layout.toCube(layout.faceIndexAt(pos.getX()), pos.getX(), pos.getY(), pos.getZ(), cube);
		return new BlockPos(cube[0], cube[1], cube[2]);
	}
}
