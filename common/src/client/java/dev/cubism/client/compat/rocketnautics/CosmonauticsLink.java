package dev.cubism.client.compat.rocketnautics;

import dev.cubism.platform.Platform;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.orbit.universe.PlanetDimensionData;
import dev.devce.rocketnautics.content.orbit.universe.UniverseDefinition;
import net.minecraft.world.level.Level;

/**
 * Calls into Cosmonautics. The nested class holds the Cosmonautics types, so the JVM loads them only when the mod is
 * present.
 */
public final class CosmonauticsLink {
	private CosmonauticsLink() {}

	/** True when Cosmonautics draws the universe in the sky of this level: the sun, the moon and the planets in 3D. */
	public static boolean drawsUniverse(Level level) {
		return Platform.INSTANCE.isModLoaded("rocketnautics") && Universe.drawsUniverse(level);
	}

	private static final class Universe {
		private Universe() {}

		static boolean drawsUniverse(Level level) {
			if (!RocketConfig.CLIENT.enableCustomSky.get()) {
				return false;
			}
			UniverseDefinition universe = DeepSpaceHandler.getUniverse();
			CubePlanet planet = universe == null ? null : universe.getPlanetByDimension(level.dimension());
			PlanetDimensionData dimension = planet == null ? null : planet.linkedDimension();
			return dimension != null && dimension.renderUniverseInDimension();
		}
	}
}
