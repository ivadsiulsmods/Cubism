package dev.cubism.client.compat.sodium;

import dev.cubism.client.compat.iris.IrisFaceUniforms;
import dev.cubism.client.compat.iris.IrisLink;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cubism.client.SeamClient;
import dev.cubism.client.compat.sodium.mixin.GLRenderDeviceAccessor;
import dev.cubism.client.compat.sodium.mixin.ViewportAccessor;
import dev.cubism.client.render.SeamRenderer;
import dev.cubism.cube.SeamLayout;
import java.util.Arrays;
import java.util.Iterator;
import java.util.function.Consumer;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.gl.device.RenderDevice;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.SortBehavior;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.trigger.CameraMovement;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.render.viewport.frustum.Frustum;
import net.caffeinemc.mods.sodium.client.util.iterator.ByteIterator;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.jetbrains.annotations.Nullable;

/**
 * One Sodium section manager per face region. Sodium draws the sections around one camera, and the face regions lie
 * far apart in storage. The manager of the face that holds the camera is Sodium's own. Every other manager draws
 * from the position that the camera would have in its face, with the fold that turns its face to the camera face.
 */
public final class SeamFaces {
	/** The faces and space, whose chunks are empty but hold the entities and blocks around a camera there. */
	private static final int FACES = SeamLayout.SPACE + 1;
	private static final RenderSectionManager[] managers = new RenderSectionManager[FACES];
	private static final Vector3d[] position = new Vector3d[FACES];
	private static final int[][] motion = new int[FACES][];
	// Index 1 is the Iris shadow pass, which culls with another frustum than the main pass and keeps its own lists.
	private static final boolean[][] drawn = new boolean[2][FACES];
	private static final Vector3d[][] seen = new Vector3d[2][FACES];
	private static final Matrix4f[][] lastProjection = new Matrix4f[2][FACES];
	private static final float[][][] lastView = new float[2][FACES][];

	private static @Nullable ClientLevel level;
	private static int renderDistance;
	private static SortBehavior sortBehavior = SortBehavior.OFF;
	private static int primary = -1;
	/** The face whose manager runs or draws right now, or -1 while Sodium's own manager does. */
	private static int working = -1;

	private SeamFaces() {}

	public static boolean active() {
		return primary >= 0;
	}

	public static int primary() {
		return primary;
	}

	public static void start(ClientLevel newLevel, int distance, SortBehavior sort, int face) {
		level = newLevel;
		renderDistance = distance;
		sortBehavior = sort;
		primary = face;
	}

	/** The folded face that draws now, or -1 outside {@link #drive} and {@link #draw}. */
	public static int working() {
		return working;
	}

	public static void setPrimary(int face) {
		primary = face;
	}

	public static int faceOfChunk(int chunkX) {
		SeamLayout layout = SeamClient.layout;
		return layout == null ? 0 : layout.regionOfX((chunkX << 4) + 8);
	}

	public static int faceOfCamera(Camera camera) {
		SeamLayout layout = SeamClient.layout;
		return layout == null ? 0 : layout.regionOfX((int) Math.floor(camera.getPosition().x));
	}

	public static RenderSectionManager manager(int face) {
		if (managers[face] == null) {
			// A rebuild can ask for a face first from a light update, outside the render device's managed code
			boolean enter = !((GLRenderDeviceAccessor) RenderDevice.INSTANCE).cubism$isActive();
			if (enter) {
				RenderDevice.enterManagedCode();
			}
			try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
				managers[face] = new RenderSectionManager(level, renderDistance, sortBehavior, commandList);
			} finally {
				if (enter) {
					RenderDevice.exitManagedCode();
				}
			}
		}
		return managers[face];
	}

	public static @Nullable RenderSectionManager existing(int face) {
		return managers[face];
	}

	/** Destroys every manager but the one that Sodium destroys itself, and forgets all of them. */
	public static void destroyAllBut(@Nullable RenderSectionManager keep) {
		for (int f = 0; f < FACES; f++) {
			if (managers[f] != null && managers[f] != keep) {
				managers[f].destroy();
			}
			managers[f] = null;
			position[f] = null;
			for (int s = 0; s < 2; s++) {
				drawn[s][f] = false;
				seen[s][f] = null;
				lastProjection[s][f] = null;
				lastView[s][f] = null;
			}
		}
		primary = -1;
		level = null;
	}

	public static void forEachManager(Consumer<RenderSectionManager> action) {
		for (RenderSectionManager manager : managers) {
			if (manager != null) {
				action.accept(manager);
			}
		}
	}

	private static boolean shadowPass() {
		return SeamClient.IRIS && IrisLink.shadowsActive();
	}

	/** The camera as it would stand in face {@code face}: the inverse of the motion that carries the face to the camera face. */
	private static Vector3d foldedCamera(int[] m, Vec3 camera) {
		double cx = camera.x - m[9], cy = camera.y - m[10], cz = camera.z - m[11];
		return new Vector3d(
			m[0] * cx + m[3] * cy + m[6] * cz,
			m[1] * cx + m[4] * cy + m[7] * cz,
			m[2] * cx + m[5] * cy + m[8] * cz);
	}

	/** The search distance of the render lists that a folded manager builds now, or 0 when no limit applies. */
	private static float searchDistance;

	public static void setSearchDistance(float distance) {
		// The Iris shadow pass draws the sections that cast shadows into view, past the cylinder of the camera.
		searchDistance = working >= 0 && !shadowPass() ? distance : 0.0F;
	}

	/**
	 * True when section {@code x y z} of the folded face lies outside the cylinder that Sodium draws about the camera in
	 * the camera face. The test is the one of Sodium's occlusion culler, on the offset turned into the camera frame: high
	 * above the ground, the ground of the camera face is past the cylinder while the ground of the next face, which lies
	 * to the side, is not.
	 */
	public static boolean outsideCameraCylinder(int x, int y, int z) {
		if (working < 0 || searchDistance <= 0.0F || motion[working] == null) {
			return false;
		}
		Vector3d p = position[working];
		int[] m = motion[working];
		double dx = nearestOffset(x, p.x), dy = nearestOffset(y, p.y), dz = nearestOffset(z, p.z);
		double ex = m[0] * dx + m[1] * dy + m[2] * dz;
		double ey = m[3] * dx + m[4] * dy + m[5] * dz;
		double ez = m[6] * dx + m[7] * dy + m[8] * dz;
		return ex * ex + ez * ez >= searchDistance * searchDistance || Math.abs(ey) >= searchDistance;
	}

	/** Like Sodium, from the camera to the nearest point of the section grown by one block on each side. */
	private static double nearestOffset(int section, double camera) {
		double low = (section << 4) - 1 - camera, high = (section << 4) + 17 - camera;
		return low > 0.0 ? low : high < 0.0 ? high : 0.0;
	}

	/**
	 * What the culling of a manager depends on besides its position: the look of the camera and the fog, as Sodium checks
	 * them for its own manager, and in the shadow pass the angle of the sun, which turns the shadow frustum.
	 */
	private static float[] view(Camera camera, boolean shadow) {
		float sun = shadow && level != null ? level.getSunAngle(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)) : 0.0F;
		return new float[] {camera.getXRot(), camera.getYRot(), RenderSystem.getShaderFogEnd(), sun};
	}

	/** Runs the frame of Sodium for every face but the primary one, from the position that the camera has there. */
	public static void drive(Camera camera, Viewport viewport, boolean spectator, boolean immediately, int maxUpdates) {
		SeamLayout layout = SeamClient.layout;
		boolean shadow = shadowPass();
		int s = shadow ? 1 : 0;
		Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
		float[] view = view(camera, shadow);
		for (int f = 0; f < FACES; f++) {
			drawn[s][f] = false;
			RenderSectionManager manager = managers[f];
			if (layout == null || manager == null || f == primary) {
				continue;
			}
			int[] m = layout.motion(f, primary);
			if (m[4] == -1 && !SeamClient.seesOpposite(layout, camera.getPosition(), renderDistance * 16.0) || SeamClient.faceHidden(layout, camera.getPosition(), f)) {
				continue;
			}
			Vector3d p = foldedCamera(m, camera.getPosition());
			double reach = (f == SeamLayout.SPACE ? SeamLayout.SPACE_HALF : layout.spacing / 2.0) + renderDistance * 16.0;
			if (Math.abs(p.x - layout.offsetX(f)) > reach || Math.abs(p.z) > reach) {
				continue;
			}
			working = f;
			Frustum frustum = new FoldedFrustum(((ViewportAccessor) (Object) viewport).cubism$frustum(), m);
			Viewport folded = new Viewport(frustum, p);

			Vector3d last = seen[s][f];
			boolean moved = last == null || !last.equals(p);
			boolean changed = moved || lastProjection[s][f] == null || !projection.equals(lastProjection[s][f], 1.0E-4F)
				|| !Arrays.equals(view, lastView[s][f]);
			if (changed) {
				manager.markGraphDirty();
			}
			lastProjection[s][f] = projection;
			lastView[s][f] = view;

			manager.prepareFrame(p);
			if (moved && last != null) {
				manager.processGFNIMovement(new CameraMovement(last, p));
			}
			seen[s][f] = p;
			position[f] = p;
			motion[f] = m;

			// Iris builds no sections in the shadow pass, so one pass over the graph is all that the shadow lists need.
			int updates = shadow ? 1 : maxUpdates;
			for (int i = 0; i < updates; i++) {
				if (manager.needsUpdate()) {
					manager.update(camera, folded, spectator);
				}
				manager.cleanupAndFlip();
				manager.updateChunks(immediately);
				manager.uploadChunks();
				if (!manager.needsUpdate()) {
					break;
				}
			}
			manager.finalizeRenderLists(folded);
			manager.tickVisibleRenders();
			drawn[s][f] = true;
		}
		working = -1;
	}

	private static ChunkRenderMatrices folded(ChunkRenderMatrices matrices, int[] m) {
		Matrix4f turn = new Matrix4f(m[0], m[3], m[6], 0, m[1], m[4], m[7], 0, m[2], m[5], m[8], 0, 0, 0, 0, 1);
		return new ChunkRenderMatrices(matrices.projection(), new Matrix4f(matrices.modelView()).mul(turn));
	}

	/** Draws the solid and cutout terrain, or the translucent terrain, of every folded face that {@link #drive} prepared. */
	public static void draw(RenderType layer, ChunkRenderMatrices matrices) {
		boolean translucent = layer == RenderType.translucent();
		boolean[] faces = drawn[shadowPass() ? 1 : 0];
		// The shadow pass needs them too: the pack lays the water caustics out on the world x and z of each shadow vertex.
		boolean faceUniforms = SeamClient.IRIS;
		for (int f : translucent ? farthestFirst(faces) : ALL_FACES) {
			if (!faces[f]) {
				continue;
			}
			if (faceUniforms) {
				IrisFaceUniforms.beginFace(motion[f]);
			}
			working = f;
			ChunkRenderMatrices turned = folded(matrices, motion[f]);
			Vector3d p = position[f];
			RenderSectionManager manager = managers[f];
			if (translucent) {
				drawPass(manager, turned, DefaultTerrainRenderPasses.TRANSLUCENT, p);
			} else {
				drawPass(manager, turned, DefaultTerrainRenderPasses.SOLID, p);
				drawPass(manager, turned, DefaultTerrainRenderPasses.CUTOUT, p);
			}
		}
		working = -1;
		if (faceUniforms) {
			IrisFaceUniforms.endFaces();
		}
	}

	private static final int[] ALL_FACES = java.util.stream.IntStream.range(0, FACES).toArray();

	/**
	 * The drawn faces, the face farthest from the camera first. Water writes depth, so water drawn first hides the water
	 * of a farther face behind it.
	 */
	private static int[] farthestFirst(boolean[] faces) {
		SeamLayout layout = SeamClient.layout;
		double[] distance = new double[FACES];
		for (int f = 0; f < FACES; f++) {
			if (faces[f] && layout != null && f != SeamLayout.SPACE) {
				Vector3d p = position[f];
				distance[f] = Vector3d.length(p.x - layout.offsetX(f), p.y - layout.centerY - layout.radius, p.z);
			}
		}
		int[] order = new int[FACES];
		for (int f = 0; f < FACES; f++) {
			int i = f;
			for (; i > 0 && distance[order[i - 1]] < distance[f]; i--) {
				order[i] = order[i - 1];
			}
			order[i] = f;
		}
		return order;
	}

	private static void drawPass(RenderSectionManager manager, ChunkRenderMatrices matrices, TerrainRenderPass pass, Vector3d p) {
		manager.renderLayer(matrices, pass, p.x, p.y, p.z);
	}

	/**
	 * Draws the block entities of the faces that were drawn this frame, turned into the frame of the camera face. The
	 * dispatcher measures the distance of each one from the camera in the frame of its own face.
	 */
	public static void renderBlockEntities(Camera camera, float tickDelta, PoseStack poseStack, MultiBufferSource buffers) {
		BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
		Vec3 cameraPos = camera.getPosition();
		for (int f = 0; f < FACES; f++) {
			if (!drawn[0][f]) {
				continue;
			}
			Vector3d p = position[f];
			Vec3 faceCamera = new Vec3(p.x, p.y, p.z);
			RenderSectionManager manager = managers[f];
			Iterator<ChunkRenderList> lists = manager.getRenderLists().iterator();
			while (lists.hasNext()) {
				ChunkRenderList renderList = lists.next();
				RenderRegion region = renderList.getRegion();
				ByteIterator ids = renderList.sectionsWithEntitiesIterator();
				while (ids != null && ids.hasNext()) {
					BlockEntity[] blockEntities = region.getSection(ids.nextByteAsInt()).getCulledBlockEntities();
					if (blockEntities != null) {
						SeamRenderer.renderFoldedBlockEntities(dispatcher, blockEntities, motion[f], faceCamera, cameraPos, tickDelta, poseStack, buffers);
					}
				}
			}
			for (RenderSection section : manager.getSectionsWithGlobalEntities()) {
				BlockEntity[] blockEntities = section.getGlobalBlockEntities();
				if (blockEntities != null) {
					SeamRenderer.renderFoldedBlockEntities(dispatcher, blockEntities, motion[f], faceCamera, cameraPos, tickDelta, poseStack, buffers);
				}
			}
		}
	}
}
