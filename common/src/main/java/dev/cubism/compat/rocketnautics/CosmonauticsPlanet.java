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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Create Cosmonautics on a Cubism overworld. The Cosmonautics planet of the overworld gets the size of the cube, and
 * ships move between its six faces and deep space by the cube frame of Cubism: a ship that leaves a face starts in
 * deep space above that face of the planet, and a ship that comes down lands on the face under it.
 *
 * <p>Cosmonautics reads its planets from data packs before the server knows which world it loads, so the universe is
 * built again with the cube size once the overworld exists.
 */
public final class CosmonauticsPlanet {
	/** Ships go to deep space above this storage Y. Under it a face can store a ship on any side of the cube. */
	public static final int TRANSFER_Y = 312;
	/** Ships that come back from deep space appear at this storage Y, under {@link #TRANSFER_Y} so they do not leave again at once. */
	public static final int ARRIVAL_Y = 276;
	/**
	 * How far over the transfer height a ship starts in deep space. Cosmonautics adds 1000 blocks for planets millions
	 * of blocks across, which is several times the size of a cube.
	 */
	public static final double START_OFFSET = 128.0;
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
			planet.transferHeight = Optional.of(TRANSFER_Y);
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
			// Cosmonautics starts a resting ship moving up, so it does not start in the ground
			Vector3dc moving = velocity.lengthSquared() < 1.0E-5 ? new Vector3d(0.0, 1.0, 0.0) : velocity;
			globalVelocity = rotation.applyTo(DeepSpaceHelper.adapt(moving)).add(global.crossProduct(planet.rotationDescription().getRotationRate()));
		}
		return Pair.of(new TimeStampedPVCoordinates(date, global, globalVelocity), rotation);
	}

	/**
	 * The storage position at {@link #ARRIVAL_Y} on the face under a position in the planet frame, and the turn from
	 * that frame to the storage of the face. Over terrain higher than the arrival height, the ship arrives above it.
	 */
	public static Pair<Vector3d, Quaterniond> toFace(SeamLayout layout, TimeStampedPVCoordinates coordinates, CubePlanet planet, Level world) {
		Rotation planetFrame = planet.getRotationAtTime(coordinates.getDate()).compose(UP_TO_POLE, RotationConvention.VECTOR_OPERATOR);
		Vector3D cube = planetFrame.applyInverseTo(coordinates.getPosition());
		int face = 0;
		double level = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < SeamLayout.FACES.length; i++) {
			int[] m = layout.rotation(i);
			double up = m[1] * cube.getX() + m[4] * cube.getY() + m[7] * cube.getZ();
			if (up > level) {
				level = up;
				face = i;
			}
		}
		int[] m = layout.rotation(face);
		double u = m[0] * cube.getX() + m[3] * cube.getY() + m[6] * cube.getZ();
		double w = m[2] * cube.getX() + m[5] * cube.getY() + m[8] * cube.getZ();
		// Toward the center of the cube down to the arrival height, so a ship over an edge lands near that edge
		double arrival = ARRIVAL_Y - layout.centerY - 0.5;
		double toArrival = level > 1.0E-6 ? arrival / level : 0.0;
		double storageX = u * toArrival + layout.offsetX(face) + 0.5;
		double storageZ = w * toArrival + 0.5;
		double arrivalY = ARRIVAL_Y;
		if (world instanceof ServerLevel serverLevel) {
			int ground = serverLevel.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(storageX), Mth.floor(storageZ));
			// A ship that comes down over a mountain arrives above it, and stays under the transfer height
			arrivalY = Math.min(TRANSFER_Y - 12, Math.max(ARRIVAL_Y, ground + 24));
		}
		Vector3d storage = new Vector3d(storageX, arrivalY, storageZ);
		Rotation toGlobal = planetFrame.compose(faceToCube(layout, face), RotationConvention.VECTOR_OPERATOR);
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
