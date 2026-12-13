package dev.cubism.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * The clouds of the cube: a shell of cloud layers, one over each face at the cloud height of the level, as the
 * vanilla layer lies over a flat world. Each layer covers the wedge of its face at that height, so the six layers meet
 * at the edges of a larger cube around the planet. The layers of the faces next to the camera face are drawn turned
 * into its frame, as the terrain across a seam is.
 */
public final class CubeClouds {
	private static final ResourceLocation CLOUDS_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/clouds.png");
	/** The cloud texture holds this many cells along each side, and repeats. */
	private static final int TEXTURE_SIZE = 256;
	/** Blocks along the side of a cell and its thickness, as in vanilla. */
	private static final double CELL = 12.0;
	private static final double THICKNESS = 4.0;
	/** Blocks a tick that the clouds drift along the X of their face, as in vanilla. */
	private static final double DRIFT_SPEED = 0.03;
	/** Each face reads the texture this many cells further along, so that no two faces show the same clouds. */
	private static final int FACE_SHIFT_CELLS = 43;
	/** The layers reach at least this far from the camera, and twice the render distance beyond that. */
	private static final double MIN_REACH = 192.0;
	private static final float ALPHA = 0.8F;

	/** The cells of the texture that hold a cloud, row by row, or null before the texture is read. */
	private static boolean @Nullable [] cells;
	private static @Nullable VertexBuffer buffer;

	private CubeClouds() {}

	/** Draws the clouds of the cube in place of the vanilla layer. */
	public static void render(
		ClientLevel level, SeamLayout layout, int ticks, PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix,
		float partialTick, double camX, double camY, double camZ
	) {
		float cloudHeight = level.effects().getCloudHeight();
		boolean[] cloudCells = cells();
		int cameraRegion = SeamInteraction.regionFace(layout, camX, camZ);
		if (Float.isNaN(cloudHeight) || cloudCells == null || cameraRegion < 0) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		boolean fancy = minecraft.options.getCloudsType() == CloudStatus.FANCY;
		double reach = Math.max(MIN_REACH, minecraft.options.getEffectiveRenderDistance() * 32.0);
		double drift = (ticks + partialTick) * DRIFT_SPEED;
		Vec3 color = level.getCloudColor(partialTick);
		Vec3 camera = new Vec3(camX, camY, camZ);
		BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
		Layer layer = new Layer(builder, layout, cloudCells, cloudHeight, cloudHeight - layout.centerY, fancy, color, camera);
		for (int face = 0; face < SeamLayout.FACES.length; face++) {
			// The face opposite the camera face lies behind the planet
			if (cameraRegion == SeamLayout.SPACE || face == cameraRegion || layout.sharesSeam(cameraRegion, face)) {
				layer.build(face, cameraRegion, drift + face * FACE_SHIFT_CELLS * CELL, face * FACE_SHIFT_CELLS * CELL, reach);
			}
		}
		MeshData mesh = builder.build();
		if (mesh == null) {
			return;
		}
		if (buffer == null) {
			buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
		}
		buffer.bind();
		buffer.upload(mesh);
		FogRenderer.levelFogColor();
		poseStack.pushPose();
		poseStack.mulPose(frustumMatrix);
		// As in vanilla, fancy clouds first write their depth, so that only the nearest side of a cloud shows.
		for (int pass = fancy ? 0 : 1; pass < 2; pass++) {
			RenderType type = pass == 0 ? RenderType.cloudsDepthOnly() : RenderType.clouds();
			type.setupRenderState();
			buffer.drawWithShader(poseStack.last().pose(), projectionMatrix, RenderSystem.getShader());
			type.clearRenderState();
		}
		VertexBuffer.unbind();
		poseStack.popPose();
	}

	/** The cloud cells of the texture, read once. */
	private static boolean @Nullable [] cells() {
		if (cells != null) {
			return cells;
		}
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(CLOUDS_LOCATION);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream stream = resource.get().open(); NativeImage image = NativeImage.read(stream)) {
			boolean[] read = new boolean[TEXTURE_SIZE * TEXTURE_SIZE];
			for (int z = 0; z < TEXTURE_SIZE; z++) {
				for (int x = 0; x < TEXTURE_SIZE; x++) {
					int pixel = image.getPixelRGBA(x % image.getWidth(), z % image.getHeight());
					read[x + z * TEXTURE_SIZE] = (pixel >>> 24) != 0;
				}
			}
			cells = read;
		} catch (IOException e) {
			return null;
		}
		return cells;
	}

	/** Puts the quads of the cloud layers into one buffer, in the frame of the camera face, about the camera. */
	private static final class Layer {
		private final BufferBuilder builder;
		private final SeamLayout layout;
		private final boolean[] cells;
		private final double bottom;
		/** Half the side of a layer: the half width of the wedge of a face at the cloud height. */
		private final double half;
		private final boolean fancy;
		private final float red;
		private final float green;
		private final float blue;
		private final Vec3 camera;
		private int[] toCamera;
		private int faceX;

		Layer(BufferBuilder builder, SeamLayout layout, boolean[] cells, double bottom, double half, boolean fancy, Vec3 color, Vec3 camera) {
			this.builder = builder;
			this.layout = layout;
			this.cells = cells;
			this.bottom = bottom;
			this.half = half;
			this.fancy = fancy;
			this.red = (float) color.x;
			this.green = (float) color.y;
			this.blue = (float) color.z;
			this.camera = camera;
		}

		/**
		 * The layer of one face. Cell (i, j) of the face spans the X of the face from 12 i - {@code shiftX} and its Z from
		 * 12 j - {@code shiftZ}, about the middle of the face.
		 */
		void build(int face, int cameraRegion, double shiftX, double shiftZ, double reach) {
			this.toCamera = this.layout.motion(face, cameraRegion);
			this.faceX = this.layout.offsetX(face);
			Vec3 eye = SeamInteraction.move(this.layout.motion(cameraRegion, face), this.camera);
			double eyeX = eye.x - this.faceX;
			double eyeY = eye.y;
			double eyeZ = eye.z;
			double top = this.bottom + THICKNESS;
			int minI = Mth.floor((Math.max(-this.half, eyeX - reach) + shiftX) / CELL);
			int maxI = Mth.floor((Math.min(this.half, eyeX + reach) + shiftX) / CELL);
			int minJ = Mth.floor((Math.max(-this.half, eyeZ - reach) + shiftZ) / CELL);
			int maxJ = Mth.floor((Math.min(this.half, eyeZ + reach) + shiftZ) / CELL);
			double reachSqr = reach * reach;
			for (int i = minI; i <= maxI; i++) {
				for (int j = minJ; j <= maxJ; j++) {
					if (!this.cloud(i, j)) {
						continue;
					}
					double x0 = Math.max(-this.half, i * CELL - shiftX);
					double x1 = Math.min(this.half, (i + 1) * CELL - shiftX);
					double z0 = Math.max(-this.half, j * CELL - shiftZ);
					double z1 = Math.min(this.half, (j + 1) * CELL - shiftZ);
					double dx = (x0 + x1) * 0.5 - eyeX;
					double dz = (z0 + z1) * 0.5 - eyeZ;
					if (x1 <= x0 || z1 <= z0 || dx * dx + dz * dz > reachSqr) {
						continue;
					}
					float u = (Math.floorMod(i, TEXTURE_SIZE) + 0.5F) / TEXTURE_SIZE;
					float v = (Math.floorMod(j, TEXTURE_SIZE) + 0.5F) / TEXTURE_SIZE;
					if (!this.fancy) {
						this.quad(x0, this.bottom, z0, x1, this.bottom, z1, 0, -1, 0, u, v, 1.0F);
						continue;
					}
					if (eyeY < top) {
						this.quad(x0, this.bottom, z0, x1, this.bottom, z1, 0, -1, 0, u, v, 0.7F);
					}
					if (eyeY > this.bottom) {
						this.quad(x0, top, z0, x1, top, z1, 0, 1, 0, u, v, 1.0F);
					}
					// A side shows where the next cell has no cloud, or where the layer ends at the edge of the face
					if (eyeX < x0 && (x0 > i * CELL - shiftX || !this.cloud(i - 1, j))) {
						this.side(x0, z0, x0, z1, top, -1, 0, u, v, 0.9F);
					}
					if (eyeX > x1 && (x1 < (i + 1) * CELL - shiftX || !this.cloud(i + 1, j))) {
						this.side(x1, z1, x1, z0, top, 1, 0, u, v, 0.9F);
					}
					if (eyeZ < z0 && (z0 > j * CELL - shiftZ || !this.cloud(i, j - 1))) {
						this.side(x1, z0, x0, z0, top, 0, -1, u, v, 0.8F);
					}
					if (eyeZ > z1 && (z1 < (j + 1) * CELL - shiftZ || !this.cloud(i, j + 1))) {
						this.side(x0, z1, x1, z1, top, 0, 1, u, v, 0.8F);
					}
				}
			}
		}

		private boolean cloud(int i, int j) {
			return this.cells[Math.floorMod(i, TEXTURE_SIZE) + Math.floorMod(j, TEXTURE_SIZE) * TEXTURE_SIZE];
		}

		/** A level quad over the cell, from (x0, z0) to (x1, z1). */
		private void quad(double x0, double y0, double z0, double x1, double y1, double z1, int nx, int ny, int nz, float u, float v, float shade) {
			this.vertex(x0, y0, z1, nx, ny, nz, u, v, shade);
			this.vertex(x1, y1, z1, nx, ny, nz, u, v, shade);
			this.vertex(x1, y1, z0, nx, ny, nz, u, v, shade);
			this.vertex(x0, y0, z0, nx, ny, nz, u, v, shade);
		}

		/** An upright quad from (xa, za) to (xb, zb), from the bottom of the layer to its top. */
		private void side(double xa, double za, double xb, double zb, double top, int nx, int nz, float u, float v, float shade) {
			this.vertex(xa, this.bottom, za, nx, 0, nz, u, v, shade);
			this.vertex(xb, this.bottom, zb, nx, 0, nz, u, v, shade);
			this.vertex(xb, top, zb, nx, 0, nz, u, v, shade);
			this.vertex(xa, top, za, nx, 0, nz, u, v, shade);
		}

		/** A point of the face, at X about the middle of the face, moved into the frame of the camera face. */
		private void vertex(double x, double y, double z, int nx, int ny, int nz, float u, float v, float shade) {
			int[] m = this.toCamera;
			double sx = x + this.faceX;
			double cx = m[0] * sx + m[1] * y + m[2] * z + m[9] - this.camera.x;
			double cy = m[3] * sx + m[4] * y + m[5] * z + m[10] - this.camera.y;
			double cz = m[6] * sx + m[7] * y + m[8] * z + m[11] - this.camera.z;
			this.builder.addVertex((float) cx, (float) cy, (float) cz)
				.setUv(u, v)
				.setColor(this.red * shade, this.green * shade, this.blue * shade, ALPHA)
				.setNormal(m[0] * nx + m[1] * ny + m[2] * nz, m[3] * nx + m[4] * ny + m[5] * nz, m[6] * nx + m[7] * ny + m[8] * nz);
		}
	}
}
