package dev.cubism.worldgen;

import dev.cubism.cube.SeamLayout;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

/** Added to {@link net.minecraft.world.level.levelgen.RandomState} so that its samplers work in seam storage. */
public interface SeamRandomState {
	/**
	 * Rewrites the router for seam storage, with the climate shifted by {@code temperature} and {@code humidity} hundredths.
	 * On a flat cube, the terrain density is the flat ground of the cube, so that heights, spawn and structures find the
	 * ground that the flat blocks fill.
	 */
	void cubism$enableSeams(SeamLayout layout, int temperature, int humidity, boolean flat);

	/** The layout of {@link #cubism$enableSeams}, or null for a random state that is not in seam storage. */
	@org.jetbrains.annotations.Nullable SeamLayout cubism$layout();

	/** Rewrites the router to read cube coordinates, for maps of the cube that do not generate terrain. */
	void cubism$enableCubeCoordinates(SeamLayout layout, int temperature, int humidity);

	/**
	 * Sets up a random state and biome source for a cube: seams, flat ground, climate shift and climate rules. Set the edge rounding first. The world
	 * and the structure check of the Customize screen both use it, so that they place the same structures.
	 */
	static void setUp(RandomState random, CubeSettings settings, SeamLayout layout, NoiseGeneratorSettings noise, BiomeSource biomes) {
		int temperature = settings.shiftsClimate() ? settings.temperature() : 0;
		int humidity = settings.shiftsClimate() ? settings.humidity() : 0;
		((SeamRandomState) (Object) random).cubism$enableSeams(layout, temperature, humidity, layout.flat() != null);
		if (biomes instanceof CubeClimate.Source source) {
			source.cubism$setClimate(CubeClimate.of(settings, source.cubism$parameters(), layout));
		}
	}
}
