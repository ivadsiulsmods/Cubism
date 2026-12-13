package dev.cubism.mixin.worldgen;

import dev.cubism.cube.CubePlanetMath;
import dev.cubism.cube.SeamLayout;
import dev.cubism.worldgen.CubeDensityFunctions;
import dev.cubism.worldgen.FlatDensitySampler;
import dev.cubism.worldgen.SeamDensity;
import dev.cubism.worldgen.SeamRandomState;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Terrain, aquifers, surface rules and biomes all read the router of {@link RandomState}. In a seam level, each function
 * of the router is the seam version of the vanilla function.
 */
@Mixin(RandomState.class)
public abstract class RandomStateMixin implements SeamRandomState {
	@Shadow @Final @Mutable private NoiseRouter router;
	@Shadow @Final @Mutable private Climate.Sampler sampler;

	/** The router before the first rewrite, so that a second setup starts from vanilla again. */
	@Unique private @Nullable NoiseRouter plainRouter;
	@Unique private @Nullable SeamLayout layout;

	@Override
	public @Nullable SeamLayout cubism$layout() {
		return this.layout;
	}

	@Override
	public void cubism$enableSeams(SeamLayout layout, int temperature, int humidity, boolean flat) {
		if (this.plainRouter == null) {
			this.plainRouter = this.router;
		}
		this.layout = layout;
		SeamDensity seams = new SeamDensity((RandomState) (Object) this, layout);
		NoiseRouter router = CubeDensityFunctions.map(CubeDensityFunctions.withClimateShift(this.plainRouter, temperature, humidity), seams::rewrite);
		if (flat) {
			router = CubeDensityFunctions.withFinalDensity(router, new FlatDensitySampler(layout));
		}
		this.router = router;
		this.sampler = cubism$climateSampler(router, this.sampler.spawnTarget());
	}

	@Override
	public void cubism$enableCubeCoordinates(SeamLayout layout, int temperature, int humidity) {
		if (this.plainRouter == null) {
			this.plainRouter = this.router;
		}
		this.layout = null;
		this.router = CubeDensityFunctions.rewriteRouter(
			(RandomState) (Object) this, CubeDensityFunctions.withClimateShift(this.plainRouter, temperature, humidity), layout.centerY, layout.radius,
			CubePlanetMath.TOP_SURFACE_Y, layout.innerBedrockRadius, layout.deepslateDepth, layout.edgeRounding(), layout.land()
		);
		this.sampler = cubism$climateSampler(this.router, this.sampler.spawnTarget());
	}

	/** The climate sampler as vanilla makes it, with the caches and references of the router taken out. */
	@Unique
	private static Climate.Sampler cubism$climateSampler(NoiseRouter router, java.util.List<Climate.ParameterPoint> spawnTarget) {
		DensityFunction.Visitor plain = new DensityFunction.Visitor() {
			@Override
			public DensityFunction apply(DensityFunction fn) {
				if (fn instanceof DensityFunctions.HolderHolder holder) {
					return holder.function().value();
				}
				return fn instanceof DensityFunctions.Marker marker ? marker.wrapped() : fn;
			}
		};
		return new Climate.Sampler(
			router.temperature().mapAll(plain),
			router.vegetation().mapAll(plain),
			router.continents().mapAll(plain),
			router.erosion().mapAll(plain),
			router.depth().mapAll(plain),
			router.ridges().mapAll(plain),
			spawnTarget
		);
	}
}
