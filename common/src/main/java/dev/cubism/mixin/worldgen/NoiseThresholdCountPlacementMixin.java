package dev.cubism.mixin.worldgen;

import dev.cubism.cube.SeamLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.placement.NoiseThresholdCountPlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.RepeatingPlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Patches of flowers and grass read their noise at the cube surface point over the chunk, as coral reefs do. */
@Mixin(NoiseThresholdCountPlacement.class)
public abstract class NoiseThresholdCountPlacementMixin extends RepeatingPlacement {
	/** The noise scale of vanilla. */
	private static final double CUBISM$FACTOR = 200.0;

	@Shadow
	@Final
	private double noiseLevel;

	@Shadow
	@Final
	private int belowNoise;

	@Shadow
	@Final
	private int aboveNoise;

	@Override
	public Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos origin) {
		SeamLayout layout = SeamLayout.of(context.generator());
		int count = layout == null || !layout.inRegion(origin.getX(), origin.getZ()) ? this.count(random, origin) : this.cubism$count(layout, origin);
		return IntStream.range(0, count).mapToObj(i -> origin);
	}

	private int cubism$count(SeamLayout layout, BlockPos origin) {
		double[] surface = new double[3];
		layout.surfacePoint(origin.getX(), origin.getZ(), surface);
		double noise = Biome.BIOME_INFO_NOISE.noiseLevels[0].getValue(surface[0] / CUBISM$FACTOR, surface[1] / CUBISM$FACTOR, surface[2] / CUBISM$FACTOR);
		return noise < this.noiseLevel ? this.belowNoise : this.aboveNoise;
	}
}
