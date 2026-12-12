package dev.cubism.worldgen;

import dev.cubism.cube.SeamLayout;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/** The terrain density of a flat cube: the depth under the cube surface, so the ground is solid up to the surface. */
public record FlatDensitySampler(SeamLayout layout) implements DensityFunction.SimpleFunction {
	@Override
	public double compute(FunctionContext context) {
		int x = context.blockX();
		int z = context.blockZ();
		return this.layout.inRegion(x, z) ? this.layout.depthAt(x, context.blockY(), z) : -1.0;
	}

	@Override
	public double minValue() {
		return -Double.MAX_VALUE;
	}

	@Override
	public double maxValue() {
		return Double.MAX_VALUE;
	}

	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		return CubeDensityFunctions.unsaved(this);
	}
}
