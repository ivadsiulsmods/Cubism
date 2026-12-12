package dev.cubism.mixin.worldgen;

import dev.cubism.cube.SeamLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.placement.NoiseBasedCountPlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.RepeatingPlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Coral reefs and other noise-based counts read their noise at the cube surface point over the chunk. Vanilla reads it at
 * the storage x and z, which jump at each edge, so a reef zone on one face ended at the edge.
 */
@Mixin(NoiseBasedCountPlacement.class)
public abstract class NoiseBasedCountPlacementMixin extends RepeatingPlacement {
	@Shadow
	@Final
	private int noiseToCountRatio;

	@Shadow
	@Final
	private double noiseFactor;

	@Shadow
	@Final
	private double noiseOffset;

	@Override
	public Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos origin) {
		SeamLayout layout = SeamLayout.of(context.generator());
		int count = layout == null || !layout.inRegion(origin.getX(), origin.getZ()) ? this.count(random, origin) : this.cubism$count(layout, origin);
		return IntStream.range(0, count).mapToObj(i -> origin);
	}

	private int cubism$count(SeamLayout layout, BlockPos origin) {
		double[] surface = new double[3];
		layout.surfacePoint(origin.getX(), origin.getZ(), surface);
		double factor = this.noiseFactor;
		double noise = Biome.BIOME_INFO_NOISE.noiseLevels[0].getValue(surface[0] / factor, surface[1] / factor, surface[2] / factor);
		return (int) Math.ceil((noise + this.noiseOffset) * this.noiseToCountRatio);
	}
}
