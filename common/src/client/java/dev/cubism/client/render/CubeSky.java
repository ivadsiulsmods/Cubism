package dev.cubism.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cubism.client.compat.rocketnautics.CosmonauticsLink;
import dev.cubism.time.CubeTime;
import dev.cubism.time.CubeTimeLevel;
import dev.cubism.cube.SeamLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.CubicSampler;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector2fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

/**
 * The air of the cube: a shell around the rounded cube, thick at the ground and thin at the build limit. The shader
 * walks each view ray through the shell. Every bit of air on the ray has the vanilla sky and fog color of the time
 * that the sun gives it there, so the sky over a neighbor face shows the day or night of that face. Where the ray
 * leaves the shell, space with its stars shows through.
 *
 * <p>Vanilla tints the fog with the sunrise and sunset glow when the camera looks toward the sun. That look changes
 * with the face the camera is on, so here each bit of air gets the glow toward the sun on its own horizon.
 *
 * <p>The colors come from a table of the vanilla timeline over one day, sampled each frame at the camera, so biome
 * and weather change them as in vanilla. All state here is used on the render thread only.
 */
public final class CubeSky {
	private static final int TABLE_SIZE = 96;

	private static final ResourceLocation SUN_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
	private static final ResourceLocation MOON_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");

	/** The air shader, which also draws black space under the stars. Set when the shaders load. */
	private static @Nullable ShaderInstance airShader;
	private static @Nullable VertexBuffer box;
	private static @Nullable DynamicTexture table;
	// The colors of the table change at most once a tick. 96 times 4 attribute samples each frame were 7% of the
	// render thread (#19).
	private static long tableTick = Long.MIN_VALUE;
	private static float tableOrbit;
	private static @Nullable ClientLevel tableLevel;
	private static boolean active;
	private static final Matrix4f FRAME = new Matrix4f();
	private static final Vector3f SUN = new Vector3f();
	private static float radius;
	/** The air turns from the one of the face under the camera to the one of the whole planet over this height range. */
	private static final double ORBIT_START = 64.0;
	private static final double ORBIT_SPAN = 400.0;
	/** 0 on the ground, 1 well above the air: how much the sky is that of the planet seen from afar. */
	private static float orbit;
	/** The sky fog distance read at the middle of a face, the same wherever the camera is. */
	private static float planetSkyEnd = 1.0F;
	/** 0 below the top of the stratosphere, 1 {@link #FOG_CLEAR_SPAN} blocks above it or near the side limit to space: how far the weather is cleared. */
	private static float fogClear;
	/** Less than the height over the stratosphere where the camera goes to space (SeamLayout), which has no weather. */
	private static final double FOG_CLEAR_SPAN = 20.0;
	private static double sq(double v) {
		return v * v;
	}
	private static float starMax;
	private static float moonBrightness;

	private static @Nullable Matrix3f celestial;
	private static final Matrix3f TILT = new Matrix3f();
	private static final Vector3f SURFACE_UP = new Vector3f(0.0F, 1.0F, 0.0F);
	private static final Matrix4f CUBE_FROM_FEET = new Matrix4f();
	private static final Vector3f LAST_CUBE_CAMERA = new Vector3f();
	private static final Vector2f PLANE_SCROLL = new Vector2f();
	private static final Vector3f VIEW_UP = new Vector3f(0.0F, 1.0F, 0.0F);
	private static boolean cubeLevel;
	private static float core;
	/** The sky color of the full day at the camera, the brightest of the day. */
	private static final Vector3f DAY_SKY = new Vector3f();
	/** The brightest channel of {@link #DAY_SKY}. */
	private static float daySkyMax = 1.0E-4F;
	private static float centerY;

	private CubeSky() {}

	/** The sky frame in the camera face from the last extract, whose columns are the side, the sun and the axis of the sun. */
	public static @Nullable Matrix3f celestial() {
		return celestial;
	}

	/**
	 * The sky frame for shader packs that place the sun around +Y of the face frame. That up turns a quarter turn at an
	 * edge, so the frame is tilted until the surface normal under the camera is +Y. The elevation of the sun then agrees
	 * with the local time, but the sun turns in view where the camera crosses an edge.
	 */
	public static @Nullable Matrix3f tiltedCelestial() {
		return celestial == null ? null : new Matrix3f(TILT).mul(celestial);
	}

	/** How far along the ground the shadow map of a pack reaches at most, past the farthest shadow distance of the presets. */
	private static final float SHADOW_REACH = 256.0F;
	private static final float REACH_STEP = 8.0F;
	private static final int REACH_DIRECTIONS = 8;

	/**
	 * Which light a patched shader pack casts its one shadow map from: +1 for the sun, -1 for the moon opposite it. The pack
	 * lights each point by its own time of day, and a point lit by the other light than the map reads no shadows. Sunlight
	 * without shadows is a harsh glare, while moonlight without them hardly shows. So the map stays with the sun while any
	 * ground within its reach is lit by the sun. Near an edge that is ground on the next face, which can have day while
	 * the camera has night.
	 */
	public static float shadowLightSign() {
		if (celestial == null) {
			return 1.0F;
		}
		Vector3f sun = celestial.getColumn(1, new Vector3f());
		Vector3f axis = celestial.getColumn(2, new Vector3f());
		if (packLightIsSun(sun, axis, SURFACE_UP)) {
			return 1.0F;
		}
		// Walk away from the camera over the rounded shell at the height of the camera, in the directions around it.
		Matrix3f cubeFromFace = CUBE_FROM_FEET.get3x3(new Matrix3f());
		Matrix3f faceFromCube = new Matrix3f(cubeFromFace).transpose();
		Vector3f camera = CUBE_FROM_FEET.getTranslation(new Vector3f());
		Vector3f up = cubeFromFace.transform(new Vector3f(SURFACE_UP));
		float height = Math.max(camera.distance(clampToCore(camera)), 1.0F);
		Vector3f first = up.cross(Math.abs(up.y) < 0.9F ? new Vector3f(0.0F, 1.0F, 0.0F) : new Vector3f(1.0F, 0.0F, 0.0F), new Vector3f()).normalize();
		Vector3f second = up.cross(first, new Vector3f());
		Vector3f point = new Vector3f();
		Vector3f direction = new Vector3f();
		Vector3f normal = new Vector3f();
		Vector3f faceNormal = new Vector3f();
		for (int i = 0; i < REACH_DIRECTIONS; i++) {
			double angle = i * 2.0 * Math.PI / REACH_DIRECTIONS;
			point.set(camera);
			direction.set(first).mul((float) Math.cos(angle)).fma((float) Math.sin(angle), second);
			for (float walked = REACH_STEP; walked <= SHADOW_REACH; walked += REACH_STEP) {
				point.fma(REACH_STEP, direction);
				Vector3f base = clampToCore(point);
				normal.set(point).sub(base).normalize();
				point.set(base).fma(height, normal);
				direction.fma(-direction.dot(normal), normal).normalize();
				if (packLightIsSun(sun, axis, faceFromCube.transform(normal, faceNormal))) {
					return 1.0F;
				}
			}
		}
		return -1.0F;
	}

	private static Vector3f clampToCore(Vector3f point) {
		return new Vector3f(Mth.clamp(point.x, -core, core), Mth.clamp(point.y, -core, core), Mth.clamp(point.z, -core, core));
	}

	/**
	 * Whether the pack lights ground with this up by the sun rather than the moon, in the face frame of the camera. It
	 * takes the time of day as cubismSunAngle and the timeAngle of the pack do. The pack turns its light over about 12
	 * degrees past sunset and before sunrise, not at the horizon.
	 */
	private static boolean packLightIsSun(Vector3f sun, Vector3f axis, Vector3f up) {
		double axial = axis.dot(up);
		double local = Math.acos(Mth.clamp(sun.dot(up) / Math.max(Math.sqrt(Math.max(1.0 - axial * axial, 0.0)), 0.5), -1.0, 1.0));
		if (sun.dot(axis.cross(up, new Vector3f())) < 0.0F) {
			local = -local;
		}
		double d = Mth.frac(local / (2.0 * Math.PI));
		double sunAngle = Mth.frac((2.0 * d + 0.5 - Math.cos(d * Math.PI) * 0.5) / 3.0 + 0.25);
		double tAmin = Mth.frac(sunAngle - 0.033333333);
		double tAlin = tAmin < 0.433333333 ? tAmin * 1.15384615385 : tAmin * 0.882352941176 + 0.117647058824;
		double hA = tAlin > 0.5 ? 1.0 : 0.0;
		double tAfrc = Mth.frac(tAlin * 2.0);
		double tAfrs = tAfrc * tAfrc * (3.0 - 2.0 * tAfrc);
		double tAmix = hA < 0.5 ? 0.3 : -0.1;
		double timeAngle = (tAfrc * (1.0 - tAmix) + tAfrs * tAmix + hA) * 0.5;
		return timeAngle < 0.5325 || timeAngle > 0.9675;
	}

	public static void setCelestial(@Nullable Matrix3f frame) {
		celestial = frame;
	}

	/** The unit surface normal under the camera, in the face frame of the camera. */
	public static Vector3f surfaceUp() {
		return SURFACE_UP;
	}

	/**
	 * Sets the surface normal at a point of the camera face. It is set in every level, also where the cube has no sun,
	 * as the Nether shaders read it. Off the cube it is straight up.
	 */
	public static void setSurfaceUp(@Nullable SeamLayout layout, Vec3 body) {
		if (layout == null) {
			SURFACE_UP.set(0.0F, 1.0F, 0.0F);
			return;
		}
		double[] up = CubeTime.surfaceNormal(layout, body.x, body.y, body.z);
		SURFACE_UP.set((float) up[0], (float) up[1], (float) up[2]).normalize();
	}

	/**
	 * Sets the turn from the frame of the camera face to the one of the cube, the camera in the cube frame, and the up of
	 * the view. It is set in every cube level, as the Nether shaders read it.
	 */
	public static void setCubeFrame(SeamLayout layout, Vec3 camera, Vector3fc viewUp) {
		cubeLevel = true;
		VIEW_UP.set(viewUp);
		int face = layout.regionOfX(Mth.floor(camera.x));
		int[] m = layout.rotation(face);
		FRAME.identity();
		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 3; column++) {
				FRAME.setRowColumn(row, column, m[row * 3 + column]);
			}
		}
		// About the center of the cube, which is the center of a block (see CubeTime.surfaceNormal).
		double x = camera.x - layout.offsetX(face) - 0.5;
		double y = camera.y - layout.centerY - 0.5;
		double z = camera.z - 0.5;
		Vector3f cube = new Vector3f((float) (m[0] * x + m[1] * y + m[2] * z), (float) (m[3] * x + m[4] * y + m[5] * z), (float) (m[6] * x + m[7] * y + m[8] * z));
		FRAME.setColumn(3, new Vector4f(cube, 1.0F));
		CUBE_FROM_FEET.set(FRAME);
		// The step of the camera, in the frame turned so that the up of the view is y. That frame turns smoothly over an
		// edge, while the frame of the camera face turns at once at a crossing. A jump of a teleport does not count.
		Vector3f step = cube.sub(LAST_CUBE_CAMERA, new Vector3f());
		if (step.lengthSquared() < 16.0F * 16.0F) {
			FRAME.get3x3(new Matrix3f()).transpose().transform(step);
			new Quaternionf().rotationTo(VIEW_UP, new Vector3f(0.0F, 1.0F, 0.0F)).transform(step);
			PLANE_SCROLL.add(step.x, step.z);
		}
		LAST_CUBE_CAMERA.set(cube);
	}

	/**
	 * How far the camera went over the ground, in the frame turned so that the up of the view is y. Effects of a shader
	 * pack that lie on a plane over the camera scroll with it in place of the x and z of the camera, which jump at a
	 * crossing.
	 */
	public static Vector2fc planeScroll() {
		return PLANE_SCROLL;
	}

	/**
	 * The up of the view in the face frame of the camera, as the edge camera turns it over an edge. The plane effects lie
	 * under it, so that they turn with the ground the view shows. The up of the time of day turns over a much wider band.
	 */
	public static Vector3fc viewUp() {
		return VIEW_UP;
	}

	/** True in every level of the cube, the Nether too, from the last frame. */
	public static boolean cubeLevel() {
		return cubeLevel;
	}

	/** Off the cube the plane is the flat ground, and the scroll is the x and z of the camera, as the pack has them. */
	public static void setFlatScroll(Vec3 camera) {
		cubeLevel = false;
		VIEW_UP.set(0.0F, 1.0F, 0.0F);
		PLANE_SCROLL.set((float) camera.x, (float) camera.z);
		// The next cube level starts from a jump, which does not count.
		LAST_CUBE_CAMERA.set(Float.MAX_VALUE);
	}

	/** Takes a position relative to the camera in the face frame of the camera to cube coordinates about the center. */
	public static Matrix4f cubeFromFeet() {
		return CUBE_FROM_FEET;
	}

	/** Half the size of the box whose rounded shells are the levels of equal height over the cube. */
	public static float core() {
		return core;
	}

	public static float centerY() {
		return centerY;
	}

	public static boolean active() {
		return active;
	}

	/** Brightness of the moon: full at night, faint on a day sky. */
	public static float moonBrightness() {
		return moonBrightness;
	}

	public static Vector3fc daySky() {
		return DAY_SKY;
	}

	/** 0 on the ground, 1 well above the air: how far the camera is into orbit. */
	public static float orbit() {
		return orbit;
	}

	public static float fogClear() {
		return fogClear;
	}

	/** The direction toward the sun in the cube frame. */
	public static Vector3fc sun() {
		return SUN;
	}

	public static float starMax() {
		return starMax;
	}

	private static void fillTable(ClientLevel level, CubeTime.State time, DynamicTexture texture, Vec3 sample, Vec3 planet) {
		float maxStars = 0.0F;
		float maxSky = 1.0E-4F;
		for (int i = 0; i < TABLE_SIZE; i++) {
			// The middle of the texel, where the linear filter of the shaders gives it in full. From its start, a reading of
			// the table lagged vanilla by half a texel, which is not the same at the mirrored times of the dawn and the dusk.
			long sampleTicks = (2L * i + 1) * CubeTime.DAY_TICKS / (2 * TABLE_SIZE);
			Vector3fc sky = time.sampleAt(sampleTicks, () -> skyColor(level, sample));
			Vector3fc fog = time.sampleAt(sampleTicks, () -> fogColor(level, sample));
			float stars = time.sampleAt(sampleTicks, () -> starBrightness(level));
			Vector4fc glow = time.sampleAt(sampleTicks, () -> glow(level));
			if (orbit > 0.0F) {
				// The colors of a biome belong to the ground under the camera. The planet seen from afar has one set, read
				// at the same place whatever the camera is over, or the whole sky changes where the camera crosses a biome.
				Vector3fc planetSky = time.sampleAt(sampleTicks, () -> skyColor(level, planet));
				Vector3fc planetFog = time.sampleAt(sampleTicks, () -> fogColor(level, planet));
				float planetStars = time.sampleAt(sampleTicks, () -> starBrightness(level));
				Vector4fc planetGlow = time.sampleAt(sampleTicks, () -> glow(level));
				sky = new Vector3f(sky).lerp(planetSky, orbit);
				fog = new Vector3f(fog).lerp(planetFog, orbit);
				stars = Mth.lerp(orbit, stars, planetStars);
				glow = new org.joml.Vector4f(glow).lerp(planetGlow, orbit);
			}
			texture.getPixels().setPixelRGBA(i, 0, abgr(stars, sky.x(), sky.y(), sky.z()));
			texture.getPixels().setPixelRGBA(i, 1, abgr(1.0F, fog.x(), fog.y(), fog.z()));
			texture.getPixels().setPixelRGBA(i, 2, abgr(glow.w(), glow.x(), glow.y(), glow.z()));
			maxStars = Math.max(maxStars, stars);
			float brightest = Math.max(sky.x(), Math.max(sky.y(), sky.z()));
			if (brightest > maxSky) {
				maxSky = brightest;
				DAY_SKY.set(sky);
			}
		}
		texture.upload();
		starMax = Math.max(maxStars, 0.01F);
		daySkyMax = maxSky;
	}

	/**
	 * Samples the colors of the day and the position of the camera and the sun for the next frame. The local time and
	 * the up come from the body center, the same point as the attribute probe of the camera (see CameraMixin).
	 */
	public static void extract(ClientLevel level, Vec3 camera, Vec3 body, double ticks) {
		SeamLayout layout = SeamLayout.of(level);
		CubeTime.State time = ((CubeTimeLevel) level).cubism$cubeTime();
		active = layout != null && time != null;
		if (!active) {
			return;
		}
		// A shader pack reads the texture of the planet on the ground too, for its auroras.
		PlanetView.prepare();
		Vec3 sample = layout.ownerStorage(camera);
		Vec3 planet = new Vec3(layout.offsetX(0) + 0.5, layout.centerY + layout.radius, 0.5);
		DynamicTexture texture = table;
		if (texture == null) {
			texture = new DynamicTexture(TABLE_SIZE, 3, false);
			// The shader reads the table along the day, which wraps at midnight.
			texture.setFilter(true, false);
			texture.bind();
			GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
			table = texture;
		}
		if (level.getGameTime() != tableTick || orbit != tableOrbit || level != tableLevel) {
			tableTick = level.getGameTime();
			tableOrbit = orbit;
			tableLevel = level;
			fillTable(level, time, texture, sample, planet);
		}
		radius = layout.radius;
		// LevelRendererMixin has set the surface up and the frame of the camera this frame.
		TILT.rotation(new Quaternionf().rotationTo(SURFACE_UP, new Vector3f(0.0F, 1.0F, 0.0F)));
		core = layout.radius - CubeTime.EDGE_BLEND;
		centerY = layout.centerY;

		// The fog of vanilla at the camera follows the local time there, which the shader needs to match the horizon.
		long cameraTicks = Math.floorMod((long) ticks + CubeTime.offsetTicks(layout, ticks, body.x, body.y, body.z), CubeTime.DAY_TICKS);
		double cubeX = FRAME.m30();
		double cubeY = FRAME.m31();
		double cubeZ = FRAME.m32();
		FRAME.m33(cameraTicks);
		// How high the camera is over the rounded cube, from cloud height to well past the top of the air.
		double over = Math.sqrt(sq(cubeX - Math.clamp(cubeX, -core, core)) + sq(cubeY - Math.clamp(cubeY, -core, core))
			+ sq(cubeZ - Math.clamp(cubeZ, -core, core))) - CubeTime.EDGE_BLEND - ORBIT_START;
		orbit = (float) Mth.smoothstep(Mth.clamp(over / ORBIT_SPAN, 0.0, 1.0));
		double aboveAir = over + ORBIT_START - (layout.stratosphereTop() - layout.radius);
		// Near an edge an entity moves to space by its side distance, before it is over the stratosphere.
		double ax = Math.abs(cubeX);
		double ay = Math.abs(cubeY);
		double az = Math.abs(cubeZ);
		double side = Math.max(Math.min(ax, ay), Math.min(Math.max(ax, ay), az));
		double toSide = side - layout.sideSpaceLevel() + 4.0 + FOG_CLEAR_SPAN;
		fogClear = (float) Mth.smoothstep(Mth.clamp(Math.max(aboveAir, toSide) / FOG_CLEAR_SPAN, 0.0, 1.0));
		double[] sun = CubeTime.sunDirection(ticks);
		SUN.set(sun[0], sun[1], sun[2]);

		Vector3fc cameraSky = skyColor(level, sample);
		float daylight = Math.max(cameraSky.x(), Math.max(cameraSky.y(), cameraSky.z())) / daySkyMax;
		planetSkyEnd = Minecraft.getInstance().gameRenderer.getRenderDistance();
		// From orbit the moon is lit by the sun whatever the local time under the camera is.
		moonBrightness = Mth.lerp(orbit, 1.0F - 0.85F * Mth.clamp(daylight, 0.0F, 1.0F), 1.0F);
	}

	/** The sky color of vanilla at a position, with the weather. */
	private static Vector3fc skyColor(ClientLevel level, Vec3 pos) {
		Vec3 sky = level.getSkyColor(pos, 1.0F);
		return new Vector3f((float) sky.x, (float) sky.y, (float) sky.z);
	}

	/** The fog color of vanilla at a position, with the weather, before the tints that depend on the view. */
	private static Vector3fc fogColor(ClientLevel level, Vec3 pos) {
		float sunHeight = Mth.clamp(Mth.cos(level.getTimeOfDay(1.0F) * Mth.TWO_PI) * 2.0F + 0.5F, 0.0F, 1.0F);
		Vec3 fog = CubicSampler.gaussianSampleVec3(
			pos.subtract(2.0, 2.0, 2.0).scale(0.25),
			(x, y, z) -> level.effects().getBrightnessDependentFogColor(Vec3.fromRGB24(level.getBiomeManager().getNoiseBiomeAtQuart(x, y, z).value().getFogColor()), sunHeight)
		);
		float rain = level.getRainLevel(1.0F);
		float thunder = 1.0F - level.getThunderLevel(1.0F) * 0.5F;
		float redGreen = (1.0F - rain * 0.5F) * thunder;
		return new Vector3f((float) fog.x * redGreen, (float) fog.y * redGreen, (float) fog.z * (1.0F - rain * 0.4F) * thunder);
	}

	private static float starBrightness(ClientLevel level) {
		return level.getStarBrightness(1.0F) * (1.0F - level.getRainLevel(1.0F));
	}

	/** The glow of sunrise and sunset, with its strength in w. */
	private static Vector4fc glow(ClientLevel level) {
		float[] glow = level.effects().getSunriseColor(level.getTimeOfDay(1.0F), 1.0F);
		return glow == null ? new Vector4f() : new Vector4f(glow[0], glow[1], glow[2], glow[3]);
	}

	private static int abgr(float alpha, float red, float green, float blue) {
		return FastColor.ABGR32.color(channel(alpha), channel(blue), channel(green), channel(red));
	}

	private static int channel(float value) {
		return Mth.clamp(Math.round(value * 255.0F), 0, 255);
	}

	public static void setAirShader(ShaderInstance shader) {
		airShader = shader;
	}

	/** True when the cube draws its own sky this frame. */
	public static boolean drawsSky() {
		return active && celestial != null && airShader != null && table != null;
	}

	/**
	 * Draws the sky of the cube in place of the flat sky of vanilla: black space, the stars at their brightest, the air
	 * over them, which hides as much of the starlight as vanilla dims it, the sun and the moon where the one sun of the
	 * cube stands, and the planet from orbit. Vanilla draws the glow of sunrise and sunset as a fan on the horizon of the
	 * camera face, which jumped to the next face at a crossing. The air draws the glow over each part of the air.
	 */
	public static void renderSky(Matrix4f modelView, Matrix4f projection, ClientLevel level, float partialTicks, @Nullable VertexBuffer stars, Runnable skyFog) {
		Matrix3f frame = celestial;
		if (!drawsSky() || frame == null) {
			return;
		}
		FogRenderer.levelFogColor();
		RenderSystem.depthMask(false);
		drawAir(modelView, projection, true);

		PoseStack poseStack = new PoseStack();
		poseStack.mulPose(modelView);
		poseStack.mulPose(new Quaternionf().setFromNormalized(frame));
		Matrix4f sky = poseStack.last().pose();
		RenderSystem.enableBlend();
		RenderSystem.blendFuncSeparate(
			GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO
		);
		if (stars != null) {
			RenderSystem.setShaderColor(starMax, starMax, starMax, starMax);
			FogRenderer.setupNoFog();
			stars.bind();
			stars.drawWithShader(sky, projection, GameRenderer.getPositionShader());
			VertexBuffer.unbind();
			skyFog.run();
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
		}

		RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
		drawAir(modelView, projection, false);

		RenderSystem.blendFuncSeparate(
			GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO
		);
		float clear = 1.0F - level.getRainLevel(partialTicks);
		Tesselator tesselator = Tesselator.getInstance();
		RenderSystem.setShader(GameRenderer::getPositionTexShader);
		// The flat sun and moon are the sky of Cubism. Cosmonautics draws 3D bodies in their place.
		if (!CosmonauticsLink.drawsUniverse(level)) {
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, clear);
			RenderSystem.setShaderTexture(0, SUN_LOCATION);
			float size = 30.0F;
			BufferBuilder builder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
			builder.addVertex(sky, -size, 100.0F, -size).setUv(0.0F, 0.0F);
			builder.addVertex(sky, size, 100.0F, -size).setUv(1.0F, 0.0F);
			builder.addVertex(sky, size, 100.0F, size).setUv(1.0F, 1.0F);
			builder.addVertex(sky, -size, 100.0F, size).setUv(0.0F, 1.0F);
			BufferUploader.drawWithShader(builder.buildOrThrow());
			// Vanilla never shows the moon on a full day sky. On the cube it can stand high in the day, so it fades.
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, clear * moonBrightness);
			RenderSystem.setShaderTexture(0, MOON_LOCATION);
			size = 20.0F;
			int phase = level.getMoonPhase();
			float u0 = (phase % 4) / 4.0F;
			float v0 = (phase / 4 % 2) / 2.0F;
			float u1 = (phase % 4 + 1) / 4.0F;
			float v1 = (phase / 4 % 2 + 1) / 2.0F;
			builder = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
			builder.addVertex(sky, -size, -100.0F, size).setUv(u1, v1);
			builder.addVertex(sky, size, -100.0F, size).setUv(u0, v1);
			builder.addVertex(sky, size, -100.0F, -size).setUv(u0, v0);
			builder.addVertex(sky, -size, -100.0F, -size).setUv(u1, v0);
			BufferUploader.drawWithShader(builder.buildOrThrow());
		}
		RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
		RenderSystem.defaultBlendFunc();

		// The planet draws after the sun and the moon, so that it hides them when they are behind it.
		renderPlanet(modelView, projection);
		RenderSystem.disableBlend();
		RenderSystem.depthMask(true);
	}

	private static void setUniforms(ShaderInstance shader) {
		shader.safeGetUniform("CubeFrame").set(FRAME);
		shader.safeGetUniform("CubeParams").set(radius, starMax, orbit, planetSkyEnd);
		shader.safeGetUniform("SunDirection").set(SUN.x, SUN.y, SUN.z);
	}

	/** Draws the box around the camera with the air shader, or black space under the stars. */
	private static void drawAir(Matrix4f modelView, Matrix4f projection, boolean space) {
		ShaderInstance shader = airShader;
		DynamicTexture texture = table;
		if (shader == null || texture == null) {
			return;
		}
		VertexBuffer vertices = box;
		if (vertices == null) {
			vertices = buildBox();
			box = vertices;
		}
		setUniforms(shader);
		shader.safeGetUniform("Space").set(space ? 1 : 0);
		RenderSystem.setShaderTexture(0, texture.getId());
		RenderSystem.disableCull();
		vertices.bind();
		vertices.drawWithShader(modelView, projection, shader);
		VertexBuffer.unbind();
		RenderSystem.enableCull();
	}

	/**
	 * Draws the coarse planet over the stars, when the camera is in orbit. The columns of one face stand in front of
	 * another near an edge, so the mesh tests and writes depth, in a thin band at the far end of the range, behind all
	 * terrain. Then it puts back the depth of open sky over the same triangles: the clouds read that depth to find the
	 * sky, and the planet is sky to them.
	 */
	private static void renderPlanet(Matrix4f modelView, Matrix4f projection) {
		VertexBuffer mesh = orbit > 0.0F ? PlanetView.mesh() : null;
		ShaderInstance shader = PlanetView.shader();
		if (mesh == null || shader == null) {
			return;
		}
		setUniforms(shader);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		mesh.bind();
		shader.safeGetUniform("ClearDepth").set(0);
		mesh.drawWithShader(modelView, projection, shader);
		RenderSystem.colorMask(false, false, false, false);
		RenderSystem.depthFunc(GL11.GL_ALWAYS);
		shader.safeGetUniform("ClearDepth").set(1);
		mesh.drawWithShader(modelView, projection, shader);
		RenderSystem.depthFunc(GL11.GL_LEQUAL);
		RenderSystem.colorMask(true, true, true, true);
		VertexBuffer.unbind();
		RenderSystem.depthMask(false);
	}

	/** A box around the camera. The shader turns each pixel of it into a view ray. */
	private static VertexBuffer buildBox() {
		BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
		float s = 50.0F;
		for (int axis = 0; axis < 3; axis++) {
			for (int sign = -1; sign <= 1; sign += 2) {
				Vector3f[] corners = new Vector3f[4];
				for (int c = 0; c < 4; c++) {
					float u = (c == 1 || c == 2) ? s : -s;
					float v = c >= 2 ? s : -s;
					float[] p = new float[3];
					p[axis] = sign * s;
					p[(axis + 1) % 3] = u;
					p[(axis + 2) % 3] = v;
					corners[c] = new Vector3f(p[0], p[1], p[2]);
				}
				for (int index : new int[] {0, 1, 2, 0, 2, 3}) {
					builder.addVertex(corners[index].x, corners[index].y, corners[index].z);
				}
			}
		}
		VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
		buffer.bind();
		buffer.upload(builder.buildOrThrow());
		VertexBuffer.unbind();
		return buffer;
	}
}
