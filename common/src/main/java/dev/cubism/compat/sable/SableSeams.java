package dev.cubism.compat.sable;

import dev.cubism.compat.sable.mixin.SubLevelAccessor;
import dev.cubism.CubismMod;
import dev.cubism.cube.SeamLayout;
import dev.cubism.platform.Platform;
import dev.cubism.seam.SeamCrossing;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Seam crossing, tracking, space gravity and air pressure for Sable sub-levels (used by Create Aeronautics, Offroad and
 * Simulated). Sub-level plots live far outside Cubism's face and space regions, and their physics bodies move through
 * world storage coordinates like entities.
 */
public final class SableSeams {
	private static final Vector3dc ZERO = new Vector3d();
	/** Blocks around a body that must tick before it crosses: Sable takes one block around its box. */
	private static final double ARRIVAL_MARGIN = 2.0;
	/** The ticket of a chunk under a crossing body makes the chunk tick its blocks and entities. */
	private static final int ARRIVAL_TICKET_RADIUS = 2;
	private static final Map<PhysicsPipelineBody, Vec3> POSITIONS = Collections.synchronizedMap(new WeakHashMap<>());
	/**
	 * Create Cosmonautics takes ships from the faces to its deep space under the height where Cubism would move them to
	 * its space region (see CosmonauticsPlanet), so ships on the faces stay out of that region.
	 */
	private static final boolean COSMONAUTICS = Platform.INSTANCE.isModLoaded("rocketnautics");

	private SableSeams() {}

	/** True when {@code entity} sits inside Sable's off-world plot grid rather than on the cube planet. */
	public static boolean inSubLevelPlot(Entity entity) {
		SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
		return container != null && container.inBounds(entity.blockPosition());
	}

	/** True when {@code pos} lies inside Sable's off-world plot grid, where the blocks of sub-levels are stored. */
	public static boolean inSubLevelPlot(Level level, BlockPos pos) {
		SubLevelContainer container = SubLevelContainer.getContainer(level);
		return container != null && container.inBounds(pos);
	}

	/**
	 * The nearer of a seam raycast hit and a hit on a sub-level along the same ray. The seam raycast walks the blocks
	 * of the level itself, which Sable's own raycast extends with its sub-levels, so the crosshair passed through them.
	 * A sub-level hit is in plot coordinates, so its distance is measured through Sable.
	 */
	public static BlockHitResult withSubLevels(Level level, ClipContext context, BlockHitResult hit) {
		ClipContextExtension extension = (ClipContextExtension) context;
		boolean ignoredMainLevel = extension.sable$isIgnoreMainLevel();
		BlockHitResult subLevelHit;
		extension.sable$setIgnoreMainLevel(true);
		try {
			subLevelHit = level.clip(context);
		} finally {
			extension.sable$setIgnoreMainLevel(ignoredMainLevel);
		}
		if (subLevelHit.getType() == HitResult.Type.MISS) {
			return hit;
		}
		if (hit.getType() == HitResult.Type.MISS) {
			return subLevelHit;
		}
		Vec3 from = context.getFrom();
		double subLevelDistance = Sable.HELPER.distanceSquaredWithSubLevels(level, from, subLevelHit.getLocation());
		return subLevelDistance < hit.getLocation().distanceToSqr(from) ? subLevelHit : hit;
	}

	/** Moves a sub-level position into the storage region of {@code player} so tracking distance works across seams. */
	public static Vector3dc inPlayerRegion(ServerLevel level, Player player, Vector3dc pos) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return pos;
		}
		Vec3 moved = SeamInteraction.intoRegionOf(layout, new Vec3(pos.x(), pos.y(), pos.z()), player.getX(), player.getZ());
		return moved.x == pos.x() && moved.y == pos.y() && moved.z == pos.z() ? pos : new Vector3d(moved.x, moved.y, moved.z);
	}

	/**
	 * Moves a Sable physics body across a cube seam or into/out of space when its center passes the diagonal or space
	 * boundary, rotating its pose and velocities by the same rigid motion as entities. With Create Cosmonautics a body
	 * on a face only crosses seams.
	 */
	public static void crossIfNeeded(
		ServerLevel level, PhysicsPipeline pipeline, PhysicsPipelineBody body, Vector3d pos, Quaterniond rot
	) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return;
		}
		int region = SeamInteraction.regionFace(layout, pos.x, pos.z);
		if (region < 0) {
			return;
		}
		int toFace = COSMONAUTICS && region != SeamLayout.SPACE ? -1 : layout.spaceHandoff(region, pos.x, pos.y, pos.z, -1, 0.0);
		if (toFace < 0 && region != SeamLayout.SPACE) {
			int cross = layout.crossingFace(pos.x, pos.y, pos.z, SeamCrossing.MARGIN);
			if (cross >= 0) {
				toFace = layout.crossingTarget(region, cross, pos.x, pos.y, pos.z);
			}
		}
		if (toFace < 0 || toFace == region || COSMONAUTICS && toFace == SeamLayout.SPACE) {
			return;
		}
		int[] m = layout.motion(region, toFace);
		double nx = m[0] * pos.x + m[1] * pos.y + m[2] * pos.z + m[9];
		double ny = m[3] * pos.x + m[4] * pos.y + m[5] * pos.z + m[10];
		double nz = m[6] * pos.x + m[7] * pos.y + m[8] * pos.z + m[11];
		if (body instanceof SubLevel subLevel && !arrivalLoaded(level, subLevel, nx, nz)) {
			return;
		}
		pos.set(nx, ny, nz);

		Quaterniond turn = turn(m);
		rot.premul(turn);
		if (body instanceof SubLevelAccessor accessor) {
			// Sable takes the velocity of a body from the change since its last pose, which must cross the seam too
			carry(m, accessor.cubism$lastPose());
		}

		Vector3d linear = pipeline.getLinearVelocity(body, new Vector3d());
		Vector3d angular = pipeline.getAngularVelocity(body, new Vector3d());
		rotateInPlace(m, linear);
		rotateInPlace(m, angular);

		pipeline.teleport(body, pos, rot);
		pipeline.resetVelocity(body);
		pipeline.addLinearAndAngularVelocity(body, linear, angular);
		pipeline.wakeUp(body);
	}

	/**
	 * True when the chunks under a body at its place across a seam tick. Otherwise they get a ticket, and the body crosses
	 * on a later tick, once they load. Sable loads the chunks under a body with a player on it at once, on the server
	 * thread, and a chunk that had to generate first held the server for seconds. A body without a player went to
	 * Sable's store of unloaded bodies.
	 */
	private static boolean arrivalLoaded(ServerLevel level, SubLevel subLevel, double x, double z) {
		BoundingBox3dc box = subLevel.boundingBox();
		// The body turns as it crosses, so any of its sides can lie level after it.
		double reach = Math.max(box.maxX() - box.minX(), Math.max(box.maxY() - box.minY(), box.maxZ() - box.minZ())) / 2.0 + ARRIVAL_MARGIN;
		boolean loaded = true;
		for (int chunkX = SectionPos.blockToSectionCoord(x - reach); chunkX <= SectionPos.blockToSectionCoord(x + reach); chunkX++) {
			for (int chunkZ = SectionPos.blockToSectionCoord(z - reach); chunkZ <= SectionPos.blockToSectionCoord(z + reach); chunkZ++) {
				if (!level.shouldTickBlocksAt(ChunkPos.asLong(chunkX, chunkZ))) {
					ChunkPos chunk = new ChunkPos(chunkX, chunkZ);
					level.getChunkSource().addRegionTicket(CubismMod.SEAM_SIMULATION_TICKET, chunk, ARRIVAL_TICKET_RADIUS, chunk);
					loaded = false;
				}
			}
		}
		return loaded;
	}

	public static void recordPosition(PhysicsPipelineBody body, Vector3dc pos) {
		POSITIONS.put(body, new Vec3(pos.x(), pos.y(), pos.z()));
	}

	/**
	 * Replaces Sable's constant downward gravity with Cubism's radial space pull while a sub-level is in the space
	 * region, so airships float past the exosphere and fall toward the planet near it.
	 */
	public static void applySpaceGravity(ServerLevel level, PhysicsPipelineBody body, RigidBodyHandle handle, double dt) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null || !handle.isValid()) {
			return;
		}
		Vec3 pos = POSITIONS.get(body);
		if (pos == null || SeamInteraction.regionFace(layout, pos.x, pos.z) != SeamLayout.SPACE) {
			return;
		}
		Vector3d baseGravity = DimensionPhysicsData.getGravity(level);
		double strength = baseGravity.length();
		if (strength < 1.0E-6) {
			return;
		}
		Vec3 cubePos = layout.cubeOffset(SeamLayout.SPACE, pos.x, pos.y, pos.z);
		Vec3 pull = layout.gravity.spacePull(cubePos.x, cubePos.y, cubePos.z);
		Vec3 target = pull == null ? Vec3.ZERO : pull.scale(strength);
		Vector3d delta = new Vector3d(
			(target.x - baseGravity.x) * dt,
			(target.y - baseGravity.y) * dt,
			(target.z - baseGravity.z) * dt
		);
		handle.addLinearAndAngularVelocity(delta, ZERO);
	}

	/**
	 * Maps a space-region position to its radial altitude above the cube surface so Sable's air-pressure curve does not
	 * treat negative cube Y below the bottom face as underground air.
	 */
	public static Vector3dc spaceAltitude(Level level, Vector3dc pos) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null || !layout.inSpace(Mth.floor(pos.x()), Mth.floor(pos.z()))) {
			return pos;
		}
		Vec3 cubePos = layout.cubeOffset(SeamLayout.SPACE, pos.x(), pos.y(), pos.z());
		double radial = Math.max(Math.abs(cubePos.x), Math.max(Math.abs(cubePos.y), Math.abs(cubePos.z)));
		return new Vector3d(pos.x(), layout.surfaceY + radial - layout.radius, pos.z());
	}

	/** Moves a pose by the rigid motion {@code m} of a seam, the same way {@link #crossIfNeeded} moves a body. */
	public static void carry(int[] m, Pose3d pose) {
		Vector3d p = pose.position();
		double x = m[0] * p.x + m[1] * p.y + m[2] * p.z + m[9];
		double y = m[3] * p.x + m[4] * p.y + m[5] * p.z + m[10];
		double z = m[6] * p.x + m[7] * p.y + m[8] * p.z + m[11];
		p.set(x, y, z);
		pose.orientation().premul(turn(m));
	}

	private static Quaterniond turn(int[] m) {
		Matrix3d mat = new Matrix3d(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]);
		return new Quaterniond().setFromNormalized(mat);
	}

	private static void rotateInPlace(int[] m, Vector3d v) {
		double x = m[0] * v.x + m[1] * v.y + m[2] * v.z;
		double y = m[3] * v.x + m[4] * v.y + m[5] * v.z;
		double z = m[6] * v.x + m[7] * v.y + m[8] * v.z;
		v.set(x, y, z);
	}
}
