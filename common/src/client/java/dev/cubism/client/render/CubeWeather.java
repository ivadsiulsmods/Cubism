package dev.cubism.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.cube.SeamLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;

/**
 * Rain and snow of the cube. Vanilla puts its weather columns around the camera on the camera face only. Here the
 * neighbor faces near the camera add their own columns, around the camera position in their region. All the columns
 * then go into the frame of the camera face.
 *
 * <p>The weather falls toward the rounded cube surface, not straight down in its face. Over a rounded edge these
 * paths are straight lines out from the edge of the inner box, so a column is a straight line that leans by the
 * surface direction at the camera height. Inside a face it stands straight. On the diagonal it leans 45 degrees, the
 * same for both faces, and no path crosses the diagonal, so the rain of two faces meets without a line. A leaning
 * column stops at the first block along its path, as a straight column stops at the ground.
 */
public final class CubeWeather {
	/** The rounded edges of the cube surface have this radius, as in CubeTime and the sky shader. */
	private static final double EDGE = 32.0;
	/** The faces turn into each other about the center of the local block (0, 0, 0), as the seam motion does. */
	private static final double CENTER = 0.5;
	private static final ResourceLocation RAIN_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
	private static final ResourceLocation SNOW_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/snow.png");
	/** The alpha at the camera of the rain and snow columns, as vanilla draws them. */
	private static final float RAIN_MAX_ALPHA = 1.0F;
	private static final float SNOW_MAX_ALPHA = 0.8F;

	private CubeWeather() {}

	/** One column of rain or snow, with the texture offsets and the packed light of its quad. */
	public record ColumnInstance(int x, int z, int bottomY, int topY, float uOffset, float vOffset, int lightCoords) {}

	/** Draws the rain and snow of the cube around the camera, in place of the vanilla weather of the level. */
	public static void renderSnowAndRain(ClientLevel level, SeamLayout layout, int ticks, LightTexture lightTexture, float partialTick, Vec3 cameraPos) {
		float intensity = level.getRainLevel(partialTick);
		if (intensity <= 0.0F) {
			return;
		}
		int radius = Minecraft.useFancyGraphics() ? 10 : 5;
		List<ColumnInstance> rainColumns = new ArrayList<>();
		List<ColumnInstance> snowColumns = new ArrayList<>();
		gather(level, layout, ticks, partialTick, cameraPos, radius, rainColumns, snowColumns);
		int cameraFace = layout.regionOfX(Mth.floor(cameraPos.x));
		for (int face = 0; face < SeamLayout.FACES.length; face++) {
			int[] motion = layout.motion(cameraFace, face);
			// The opposite face has its rotation entry Y at -1.
			if (face == cameraFace || motion[4] == -1) {
				continue;
			}
			Vec3 camera = SeamInteraction.move(motion, cameraPos);
			if (!reaches(layout, face, camera, radius)) {
				continue;
			}
			gather(level, layout, ticks, partialTick, camera, radius, rainColumns, snowColumns);
		}

		lightTexture.turnOnLightLayer();
		RenderSystem.disableCull();
		RenderSystem.enableBlend();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(Minecraft.useShaderTransparency());
		RenderSystem.setShader(GameRenderer::getParticleShader);
		drawColumns(layout, rainColumns, RAIN_LOCATION, cameraPos, RAIN_MAX_ALPHA, radius, intensity);
		drawColumns(layout, snowColumns, SNOW_LOCATION, cameraPos, SNOW_MAX_ALPHA, radius, intensity);
		RenderSystem.enableCull();
		RenderSystem.disableBlend();
		lightTexture.turnOffLightLayer();
	}

	/** True when a neighbor face can have columns within the weather radius of the camera. */
	public static boolean reaches(SeamLayout layout, int face, Vec3 cameraInFace, int radius) {
		double x = cameraInFace.x - layout.offsetX(face) - CENTER;
		double y = cameraInFace.y - layout.centerY - CENTER;
		double z = cameraInFace.z - CENTER;
		return Math.max(Math.abs(x), Math.abs(z)) - y < 1.5 * radius + 2.0;
	}

	/** Collects the columns around a camera position in one face region and fits them to the cube. */
	private static void gather(
		ClientLevel level, SeamLayout layout, int ticks, float partialTick, Vec3 camera, int radius, List<ColumnInstance> rainColumns,
		List<ColumnInstance> snowColumns
	) {
		List<ColumnInstance> rain = new ArrayList<>();
		List<ColumnInstance> snow = new ArrayList<>();
		collect(level, ticks, partialTick, camera, radius, rain, snow);
		fitColumns(level, layout, rain, camera, radius);
		fitColumns(level, layout, snow, camera, radius);
		rainColumns.addAll(rain);
		snowColumns.addAll(snow);
	}

	/**
	 * Makes the columns that vanilla draws around a camera position, with the same blocks, heights, random values and
	 * light, so that the weather keeps its look on a flat face.
	 */
	private static void collect(
		ClientLevel level, int ticks, float partialTick, Vec3 camera, int radius, List<ColumnInstance> rainColumns, List<ColumnInstance> snowColumns
	) {
		int i = Mth.floor(camera.x);
		int j = Mth.floor(camera.y);
		int k = Mth.floor(camera.z);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int j1 = k - radius; j1 <= k + radius; j1++) {
			for (int k1 = i - radius; k1 <= i + radius; k1++) {
				pos.set(k1, camera.y, j1);
				Biome biome = level.getBiome(pos).value();
				if (!biome.hasPrecipitation()) {
					continue;
				}
				int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, k1, j1);
				int bottom = Math.max(j - radius, surface);
				int top = Math.max(j + radius, surface);
				if (bottom == top) {
					continue;
				}
				RandomSource random = RandomSource.create((long) (k1 * k1 * 3121 + k1 * 45238971 ^ j1 * j1 * 418711 + j1 * 13761));
				pos.set(k1, bottom, j1);
				Biome.Precipitation precipitation = biome.getPrecipitationAt(pos);
				pos.set(k1, Math.max(j, surface), j1);
				if (precipitation == Biome.Precipitation.RAIN) {
					int i3 = ticks & 131071;
					int j3 = k1 * k1 * 3121 + k1 * 45238971 + j1 * j1 * 418711 + j1 * 13761 & 0xFF;
					float f2 = 3.0F + random.nextFloat();
					float f3 = -((float) (i3 + j3) + partialTick) / 32.0F * f2;
					float f4 = f3 % 32.0F;
					rainColumns.add(new ColumnInstance(k1, j1, bottom, top, 0.0F, f4, LevelRenderer.getLightColor(level, pos)));
				} else if (precipitation == Biome.Precipitation.SNOW) {
					float f1 = (float) ticks + partialTick;
					float f8 = -((float) (ticks & 511) + partialTick) / 512.0F;
					float f9 = (float) (random.nextDouble() + (double) f1 * 0.01 * (double) ((float) random.nextGaussian()));
					float f10 = (float) (random.nextDouble() + (double) (f1 * (float) random.nextGaussian()) * 0.001);
					int light = LevelRenderer.getLightColor(level, pos);
					int skyLight = ((light >> 16 & 65535) * 3 + 240) / 4;
					int blockLight = ((light & 65535) * 3 + 240) / 4;
					snowColumns.add(new ColumnInstance(k1, j1, bottom, top, f9, f8 + f10, blockLight | skyLight << 16));
				}
			}
		}
	}

	private static void drawColumns(
		SeamLayout layout, List<ColumnInstance> columns, ResourceLocation texture, Vec3 cameraPos, float maxAlpha, int radius, float intensity
	) {
		if (columns.isEmpty()) {
			return;
		}
		RenderSystem.setShaderTexture(0, texture);
		BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
		addColumns(builder, layout, columns, cameraPos, maxAlpha, radius, intensity);
		BufferUploader.drawWithShader(builder.buildOrThrow());
	}

	/**
	 * Fits the columns that vanilla made around a camera position in one face region to the cube. A column passes
	 * through the center of its block at the camera height. Columns that are outside the wedge there belong to a
	 * neighbor face and go. A leaning column runs from the top of vanilla down its path, to the first block.
	 */
	public static void fitColumns(ClientLevel level, SeamLayout layout, List<ColumnInstance> columns, Vec3 camera, int radius) {
		int face = layout.regionOfX(Mth.floor(camera.x));
		int anchorY = Mth.floor(camera.y);
		ListIterator<ColumnInstance> iterator = columns.listIterator();
		while (iterator.hasNext()) {
			ColumnInstance column = iterator.next();
			double x = column.x() + 0.5;
			double z = column.z() + 0.5;
			if (!open(level, layout, face, x, anchorY, z, false)) {
				iterator.remove();
				continue;
			}
			double[] lean = lean(layout, face, column.x(), column.z(), anchorY);
			if (lean[0] == 0.0 && lean[1] == 0.0) {
				continue;
			}
			int top = anchorY + radius;
			if (!open(level, layout, face, x + lean[0] * radius, top, z + lean[1] * radius, true)) {
				iterator.remove();
				continue;
			}
			int bottom = top;
			while (bottom > anchorY - radius) {
				int shift = bottom - 1 - anchorY;
				if (!open(level, layout, face, x + lean[0] * shift, bottom - 1, z + lean[1] * shift, true)) {
					break;
				}
				bottom--;
			}
			iterator.set(new ColumnInstance(
				column.x(), column.z(), bottom, top, column.uOffset(), column.vOffset(), column.lightCoords()
			));
		}
	}

	/** True when a point is inside the wedge of its face, and, if asked, above the ground there. */
	private static boolean open(ClientLevel level, SeamLayout layout, int face, double x, int y, double z, boolean ground) {
		double localX = x - layout.offsetX(face) - CENTER;
		double localZ = z - CENTER;
		if (Math.max(Math.abs(localX), Math.abs(localZ)) > y - layout.centerY) {
			return false;
		}
		return !ground || level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) <= y;
	}

	/**
	 * The lean of the column through the center of a block at a height, as a shift per block of height: the surface
	 * direction there, over its part along the face normal. Zero inside the flat part of a face.
	 */
	private static double[] lean(SeamLayout layout, int face, int x, int z, int y) {
		double inner = layout.radius - EDGE;
		double localX = x - layout.offsetX(face);
		double localY = y - layout.centerY;
		double qx = localX - Mth.clamp(localX, -inner, inner);
		double qy = localY - Mth.clamp(localY, -inner, inner);
		double qz = z - Mth.clamp(z, -inner, inner);
		return qy > 0.0 ? new double[] {qx / qy, qz / qy} : new double[] {0.0, 0.0};
	}

	/** Adds the quads of the columns of all faces, in the order of the list, as vanilla does. */
	public static void addColumns(
		VertexConsumer builder, SeamLayout layout, List<ColumnInstance> columns, Vec3 cameraPos, float maxAlpha, int radius,
		float intensity
	) {
		int cameraFace = layout.regionOfX(Mth.floor(cameraPos.x));
		float radiusSq = radius * radius;
		int lastFace = -1;
		int[] toCamera = null;
		Vec3 camera = cameraPos;
		for (ColumnInstance column : columns) {
			int face = layout.faceIndexAt(column.x());
			if (face != lastFace) {
				lastFace = face;
				toCamera = layout.motion(face, cameraFace);
				camera = SeamInteraction.move(layout.motion(cameraFace, face), cameraPos);
			}
			// The same anchor height as in fitColumns, so the column follows the path that was traced.
			int anchorY = Mth.floor(camera.y);
			double[] lean = lean(layout, face, column.x(), column.z(), anchorY);
			double relativeX = column.x() + 0.5 - camera.x;
			double relativeZ = column.z() + 0.5 - camera.z;
			float distanceSq = (float) (relativeX * relativeX + relativeZ * relativeZ);
			float alpha = Mth.lerp(Math.min(distanceSq / radiusSq, 1.0F), maxAlpha, 0.5F) * intensity;
			// The quad faces the camera, as in vanilla.
			double length = Math.sqrt(distanceSq);
			double halfX = length > 1.0E-4 ? -relativeZ / length / 2.0 : 0.5;
			double halfZ = length > 1.0E-4 ? relativeX / length / 2.0 : 0.0;
			double topShift = column.topY() - anchorY;
			double bottomShift = column.bottomY() - anchorY;
			double y0 = column.bottomY() - camera.y;
			double y1 = column.topY() - camera.y;
			float u0 = column.uOffset();
			float u1 = column.uOffset() + 1.0F;
			float v0 = column.bottomY() * 0.25F + column.vOffset();
			float v1 = column.topY() * 0.25F + column.vOffset();
			int light = column.lightCoords();
			vertex(builder, toCamera, relativeX - halfX + lean[0] * topShift, y1, relativeZ - halfZ + lean[1] * topShift, u0, v0, alpha, light);
			vertex(builder, toCamera, relativeX + halfX + lean[0] * topShift, y1, relativeZ + halfZ + lean[1] * topShift, u1, v0, alpha, light);
			vertex(builder, toCamera, relativeX + halfX + lean[0] * bottomShift, y0, relativeZ + halfZ + lean[1] * bottomShift, u1, v1, alpha, light);
			vertex(builder, toCamera, relativeX - halfX + lean[0] * bottomShift, y0, relativeZ - halfZ + lean[1] * bottomShift, u0, v1, alpha, light);
		}
	}

	private static void vertex(VertexConsumer builder, int[] m, double x, double y, double z, float u, float v, float alpha, int light) {
		builder.addVertex(
			(float) (m[0] * x + m[1] * y + m[2] * z),
			(float) (m[3] * x + m[4] * y + m[5] * z),
			(float) (m[6] * x + m[7] * y + m[8] * z)
		).setUv(u, v).setColor(1.0F, 1.0F, 1.0F, alpha).setLight(light);
	}
}
