package dev.cubism.compat.rocketnautics;

import com.google.gson.JsonElement;
import dev.cubism.cube.SeamLayout;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.orbit.universe.PointGravitySource;
import dev.devce.rocketnautics.content.orbit.universe.builder.PlanetDefinitionBuilder;
import dev.devce.rocketnautics.content.orbit.universe.builder.SerializablePosition;
import dev.devce.rocketnautics.content.orbit.universe.builder.UniverseDefinitionBuilder;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Rotation;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.RotationConvention;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Create Cosmonautics on a Cubism overworld. Ships rise from any face into Cubism's local space region first and cross
 * into Cosmonautics deep space only at orbital altitude, where the planet already reads at its deep-space size. Coming
 * back places the ship back into Cubism's space region just below that altitude so re-entry onto any face is smooth.
 *
 * <p>Cosmonautics reads its planets from data packs before the server knows which world it loads, so the universe is
 * built again with the cube size once the overworld exists.
 */
public final class CosmonauticsPlanet {
	/** Minimum radial altitude above the cube surface for entering Cosmonautics deep space. */
	private static final int MIN_DEEP_SPACE_ALTITUDE = 960;
	/** Maximum radial altitude above the cube surface for entering Cosmonautics deep space on huge cubes. */
	private static final int MAX_DEEP_SPACE_ALTITUDE = 2400;
	/** Multiplier on the cube radius for the deep-space transfer altitude. */
	private static final int DEEP_SPACE_RADIUS_MULT = 8;
	/**
	 * How far past the transfer altitude a ship starts in deep space, along its radial direction. Keeping this small
	 * makes the cube planet match the visual size it had right before the transition, and lets a ship return by moving
	 * just a short distance back toward the planet.
	 */
	public static final double START_OFFSET = 32.0;
	/** How far below the transfer altitude a returning ship re-enters Cubism's space region. */
	private static final double RETURN_OFFSET = 48.0;
	/** Cosmonautics transfers at 20000 blocks when a planet does not say. */
	private static final int DEFAULT_TRANSFER_HEIGHT = 20000;
	/**
	 * Cosmonautics puts a ship that comes down to a planet 1000 blocks under its transfer height. Moons of the overworld
	 * transfer here, low enough to reach from a small moon and high enough to come down over the terrain.
	 */
	private static final int MOON_TRANSFER_HEIGHT = 1400;
	private static final double MIN_MOON_RADIUS = 16.0;
	/** A moon of the overworld orbits at this part of the reach of the overworld gravity, as the Moon does in Cosmonautics. */
	private static final double MOON_ORBIT_FRACTION = 0.25;
	/** Turns the up of a face, storage +Y, to the pole of the Cosmonautics planet, as Cosmonautics does for flat worlds. */
	private static final Rotation UP_TO_POLE = new Rotation(Vector3D.PLUS_J, Vector3D.PLUS_K);
	/**
	 * Cosmonautics paints one 256 by 256 texture on every face of a planet. For the cube it holds the six faces side by
	 * side, three across and two down, so that each face of the planet shows its own face of the cube.
	 */
	private static final int ATLAS_SIZE = 256;
	private static final int ATLAS_COLUMNS = 3;
	private static final int ATLAS_ROWS = 2;
	private static final int ATLAS_TILE_WIDTH = ATLAS_SIZE / ATLAS_COLUMNS;
	private static final int ATLAS_TILE_HEIGHT = ATLAS_SIZE / ATLAS_ROWS;
	/** The corners of the faces of the planet mesh of Cosmonautics, in the frame of the planet. */
	private static final double[][][] MESH_CORNERS = {
		{{-1, 1, -1}, {-1, 1, 1}, {1, 1, 1}, {1, 1, -1}},
		{{-1, -1, -1}, {1, -1, -1}, {1, -1, 1}, {-1, -1, 1}},
		{{1, 1, -1}, {1, -1, -1}, {-1, -1, -1}, {-1, 1, -1}},
		{{-1, 1, 1}, {-1, -1, 1}, {1, -1, 1}, {1, 1, 1}},
		{{-1, 1, -1}, {-1, -1, -1}, {-1, -1, 1}, {-1, 1, 1}},
		{{1, 1, 1}, {1, -1, 1}, {1, -1, -1}, {1, 1, -1}}
	};

	/** The radius of the cube of the overworld that the server loads, or 0 when the overworld is not a cube. */
	private static volatile int cubeRadius;
	/** The cube radius that the universe was last built with. */
	private static int appliedRadius;
	private static @Nullable Map<ResourceLocation, JsonElement> planetFiles;
	private static @Nullable String overworldName;
	private static double overworldScale = 1.0;

	private CosmonauticsPlanet() {}

	/** The layout of a Cubism overworld, or null for any other level. */
	public static @Nullable SeamLayout layout(Level level) {
		SeamLayout layout = SeamLayout.of(level);
		return layout != null && layout.hasSpace() ? layout : null;
	}

	/** Called as Cosmonautics starts to build its universe from the planet files of the data packs. */
	public static void beginUniverse(Map<ResourceLocation, JsonElement> files) {
		planetFiles = new HashMap<>(files);
		appliedRadius = cubeRadius;
		overworldName = null;
		overworldScale = 1.0;
	}

	/** The planet files of the last universe build, or null when the cube size it used is still the current one. */
	public static @Nullable Map<ResourceLocation, JsonElement> rebuildFor(@Nullable SeamLayout overworld) {
		cubeRadius = overworld == null ? 0 : overworld.radius;
		return cubeRadius == appliedRadius ? null : planetFiles;
	}

	/** Radial altitude above the cube surface at which ships cross between Cubism space and Cosmonautics deep space. */
	public static int deepSpaceAltitude(int radius) {
		return Math.clamp(radius * DEEP_SPACE_RADIUS_MULT, MIN_DEEP_SPACE_ALTITUDE, MAX_DEEP_SPACE_ALTITUDE);
	}

	/**
	 * Distance from the cube surface to a storage position, using the same box metric that Cosmonautics uses in
	 * {@code DeepSpaceInstance.tick}. Works on every face and in Cubism's space region.
	 */
	public static double cubeSurfaceAltitude(SeamLayout layout, Vector3dc position) {
		int region = layout.regionAt(Mth.floor(position.x()), Mth.floor(position.z()));
		if (region < 0) {
			return 0.0;
		}
		Vec3 cube = layout.cubeOffset(region, position.x(), position.y(), position.z());
		return cubeSurfaceAltitude(cube.x, cube.y, cube.z, layout.radius);
	}

	private static double cubeSurfaceAltitude(double x, double y, double z, double radius) {
		double dx = Math.max(0.0, Math.abs(x) - radius);
		double dy = Math.max(0.0, Math.abs(y) - radius);
		double dz = Math.max(0.0, Math.abs(z) - radius);
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Nudges a storage position outward along the radial cube direction by {@code outward} blocks. */
	public static Vector3d radialNudge(SeamLayout layout, Vector3dc position, double outward) {
		int region = layout.regionOfX(Mth.floor(position.x()));
		if (region != SeamLayout.SPACE) {
			return new Vector3d(position.x(), position.y() + outward, position.z());
		}
		Vec3 cube = layout.cubeOffset(SeamLayout.SPACE, position.x(), position.y(), position.z());
		double len = cube.length();
		if (len < 1.0E-6) {
			return new Vector3d(position.x(), position.y() + outward, position.z());
		}
		double s = outward / len;
		return new Vector3d(position.x() + cube.x * s, position.y() + cube.y * s, position.z() + cube.z * s);
	}

	/**
	 * Sizes a planet before Cosmonautics builds it. The overworld gets the radius of the cube and keeps its surface
	 * gravity. Its moons shrink by the same factor and move into an orbit inside the reach of the smaller planet.
	 */
	public static void scale(PlanetDefinitionBuilder planet, UniverseDefinitionBuilder universe) {
		int radius = appliedRadius;
		if (radius <= 0 || planet.radius.isEmpty() || planet.parent.isEmpty()) {
			return;
		}
		if (planet.linkedDimension.filter(Level.OVERWORLD::equals).isPresent()) {
			double factor = radius / planet.radius.get();
			planet.radius = Optional.of((double) radius);
			planet.mu = planet.mu.map(mu -> mu * factor * factor);
			planet.transferHeight = Optional.of(deepSpaceAltitude(radius));
			overworldName = planet.name;
			overworldScale = factor;
			return;
		}
		if (!planet.parent.get().equals(overworldName)) {
			return;
		}
		double oldRadius = planet.radius.get();
		double newRadius = Math.max(MIN_MOON_RADIUS, oldRadius * overworldScale);
		double factor = newRadius / oldRadius;
		planet.radius = Optional.of(newRadius);
		planet.mu = planet.mu.map(mu -> mu * factor * factor);
		if (planet.linkedDimension.isPresent()) {
			planet.transferHeight = Optional.of(Math.min(planet.transferHeight.orElse(DEFAULT_TRANSFER_HEIGHT), MOON_TRANSFER_HEIGHT));
		}
		if (planet.position.orElse(null) instanceof SerializablePosition.CircularOrbitPeriod orbit) {
			PointGravitySource parent = universe.getGravitySource(universe.getFrameByName(overworldName), false);
			if (parent != null && Double.isFinite(parent.roi()) && parent.mu() > 0.0) {
				double distance = MOON_ORBIT_FRACTION * parent.roi();
				double period = 2.0 * Math.PI * Math.sqrt(distance * distance * distance / parent.mu());
				planet.position = Optional.of(new SerializablePosition.CircularOrbitPeriod(
					orbit.coordinateDate(),
					orbit.positionDirection(),
					orbit.orbitAxis(),
					period
				));
			}
		}
	}

	/** The position and velocity in the planet frame of a storage position on a face or in the space region, and the turn from storage to that frame. */
	public static Pair<TimeStampedPVCoordinates, Rotation> toGlobal(
		SeamLayout layout, Vector3dc position, @Nullable Vector3dc velocity, CubePlanet planet, AbsoluteDate date
	) {
		Rotation planetFrame = planet.getRotationAtTime(date).compose(UP_TO_POLE, RotationConvention.VECTOR_OPERATOR);
		int region = layout.regionOfX(Mth.floor(position.x()));
		Vec3 cube = layout.cubeOffset(region, position.x(), position.y(), position.z());
		Rotation rotation = planetFrame.compose(faceToCube(layout, region), RotationConvention.VECTOR_OPERATOR);
		Vector3D global = planetFrame.applyTo(new Vector3D(cube.x, cube.y, cube.z));
		Vector3D globalVelocity = Vector3D.ZERO;
		if (velocity != null) {
			// Cosmonautics starts a resting ship moving outward so it does not drop straight back into the planet
			Vector3dc moving;
			if (velocity.lengthSquared() < 1.0E-5) {
				if (region == SeamLayout.SPACE && cube.lengthSqr() > 1.0E-6) {
					Vec3 dir = cube.normalize();
					moving = new Vector3d(dir.x, dir.y, dir.z);
				} else {
					moving = new Vector3d(0.0, 1.0, 0.0);
				}
			} else {
				moving = velocity;
			}
			globalVelocity = rotation.applyTo(DeepSpaceHelper.adapt(moving)).add(global.crossProduct(planet.rotationDescription().getRotationRate()));
		}
		return Pair.of(new TimeStampedPVCoordinates(date, global, globalVelocity), rotation);
	}

	/**
	 * Places a ship returning from deep space into Cubism's space region just below the deep-space transfer altitude,
	 * along the same radial direction it came from, so the planet keeps the same size and orientation during re-entry.
	 */
	public static Pair<Vector3d, Quaterniond> toFace(SeamLayout layout, TimeStampedPVCoordinates coordinates, CubePlanet planet, Level world) {
		Rotation planetFrame = planet.getRotationAtTime(coordinates.getDate()).compose(UP_TO_POLE, RotationConvention.VECTOR_OPERATOR);
		Vector3D cube = planetFrame.applyInverseTo(coordinates.getPosition());
		double cx = cube.getX();
		double cy = cube.getY();
		double cz = cube.getZ();
		double targetAlt = deepSpaceAltitude(layout.radius) - RETURN_OFFSET;
		double minSpaceAlt = Math.max(64.0, layout.stratosphereTop() + 48.0 - layout.radius);
		double currentAlt = cubeSurfaceAltitude(cx, cy, cz, layout.radius);
		double norm = Math.sqrt(cx * cx + cy * cy + cz * cz);
		if (norm < 1.0E-6) {
			cy = layout.radius + targetAlt;
		} else if (currentAlt > targetAlt || currentAlt < minSpaceAlt) {
			double wantedAlt = Mth.clamp(currentAlt, minSpaceAlt, targetAlt);
			double targetNorm = layout.radius + wantedAlt;
			double scale = targetNorm / norm;
			cx *= scale;
			cy *= scale;
			cz *= scale;
		}
		Vector3d storage = new Vector3d(
			layout.offsetX(SeamLayout.SPACE) + 0.5 + cx,
			layout.centerY + 0.5 + cy,
			0.5 + cz
		);
		Rotation toGlobal = planetFrame.compose(faceToCube(layout, SeamLayout.SPACE), RotationConvention.VECTOR_OPERATOR);
		return Pair.of(storage, DeepSpaceHelper.adapt(toGlobal).conjugate());
	}

	/**
	 * Writes the storage position on the surface of the cube that a cell of the planet texture paints into {@code out}.
	 * The 256 by 256 cells of the texture hold the six faces of the planet mesh of Cosmonautics, see {@link #atlasU}.
	 */
	public static void atlasStorage(SeamLayout layout, int cellX, int cellZ, int[] out) {
		int face = Math.min(cellX / ATLAS_TILE_WIDTH, ATLAS_COLUMNS - 1) + ATLAS_COLUMNS * Math.min(cellZ / ATLAS_TILE_HEIGHT, ATLAS_ROWS - 1);
		double u = (cellX + 0.5 - tileX(face)) / tileWidth(face);
		double v = (cellZ + 0.5 - tileZ(face)) / (double) ATLAS_TILE_HEIGHT;
		double[][] corners = MESH_CORNERS[face];
		double[] point = new double[3];
		for (int i = 0; i < 3; i++) {
			double near = Mth.lerp(u, corners[0][i], corners[3][i]);
			double far = Mth.lerp(u, corners[1][i], corners[2][i]);
			point[i] = Mth.lerp(v, near, far);
		}
		Vector3D cube = UP_TO_POLE.applyInverseTo(new Vector3D(point[0], point[1], point[2]));
		int x = Mth.floor(cube.getX() * layout.radius);
		int y = Mth.floor(cube.getY() * layout.radius) + layout.centerY;
		int z = Mth.floor(cube.getZ() * layout.radius);
		layout.toStorage(layout.ownerFace(x, y, z), x, y, z, out);
	}

	/** The texture U of a point of a face of the planet mesh, at {@code u} from 0 to 1 across the face. */
	public static float atlasU(int face, float u) {
		return (tileX(face) + u * tileWidth(face)) / (float) ATLAS_SIZE;
	}

	/** The texture V of a point of a face of the planet mesh, at {@code v} from 0 to 1 across the face. */
	public static float atlasV(int face, float v) {
		return (tileZ(face) + v * ATLAS_TILE_HEIGHT) / (float) ATLAS_SIZE;
	}

	/** The corners of a face of the planet mesh, as Cosmonautics orders them. */
	public static double[][] meshCorners(int face) {
		return MESH_CORNERS[face];
	}

	private static int tileX(int face) {
		return face % ATLAS_COLUMNS * ATLAS_TILE_WIDTH;
	}

	private static int tileZ(int face) {
		return face / ATLAS_COLUMNS * ATLAS_TILE_HEIGHT;
	}

	/** The last column takes the cells that are left over. */
	private static int tileWidth(int face) {
		return face % ATLAS_COLUMNS == ATLAS_COLUMNS - 1 ? ATLAS_SIZE - tileX(face) : ATLAS_TILE_WIDTH;
	}

	/** The turn from the storage of a region to the cube frame: the columns of its rotation matrix. */
	private static Rotation faceToCube(SeamLayout layout, int region) {
		int[] m = layout.rotation(region);
		return new Rotation(
			Vector3D.PLUS_I,
			Vector3D.PLUS_J,
			new Vector3D(m[0], m[3], m[6]),
			new Vector3D(m[1], m[4], m[7])
		);
	}
}
