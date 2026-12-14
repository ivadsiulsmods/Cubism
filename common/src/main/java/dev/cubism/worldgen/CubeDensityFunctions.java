package dev.cubism.worldgen;

import com.mojang.serialization.MapCodec;
import dev.cubism.core.CoreCavern;
import dev.cubism.cube.CubePlanetMath;
import dev.cubism.cube.SeamLayout;
import dev.cubism.platform.Platform;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

public final class CubeDensityFunctions {
	private CubeDensityFunctions() {}

	/**
	 * The router with a shift added to the temperature and to the humidity, which the router calls vegetation. The shifts
	 * are in hundredths of the climate range. The biome search takes the nearest biome, so a climate beyond the range
	 * gives the most extreme biomes.
	 */
	public static NoiseRouter withClimateShift(NoiseRouter router, int temperature, int humidity) {
		if (temperature == 0 && humidity == 0) {
			return router;
		}
		return new NoiseRouter(
			router.barrierNoise(),
			router.fluidLevelFloodednessNoise(),
			router.fluidLevelSpreadNoise(),
			router.lavaNoise(),
			shifted(router.temperature(), temperature),
			shifted(router.vegetation(), humidity),
			router.continents(),
			router.erosion(),
			router.depth(),
			router.ridges(),
			router.initialDensityWithoutJaggedness(),
			router.finalDensity(),
			router.veinToggle(),
			router.veinRidged(),
			router.veinGap()
		);
	}

	private static DensityFunction shifted(DensityFunction function, int hundredths) {
		return hundredths == 0 ? function : DensityFunctions.add(function, DensityFunctions.constant(hundredths / 100.0F));
	}

	/** The router with another terrain density. */
	public static NoiseRouter withFinalDensity(NoiseRouter router, DensityFunction finalDensity) {
		return new NoiseRouter(
			router.barrierNoise(),
			router.fluidLevelFloodednessNoise(),
			router.fluidLevelSpreadNoise(),
			router.lavaNoise(),
			router.temperature(),
			router.vegetation(),
			router.continents(),
			router.erosion(),
			router.depth(),
			router.ridges(),
			router.initialDensityWithoutJaggedness(),
			finalDensity,
			router.veinToggle(),
			router.veinRidged(),
			router.veinGap()
		);
	}

	/** Applies {@code rule} to every function of the router. */
	public static NoiseRouter map(NoiseRouter router, UnaryOperator<DensityFunction> rule) {
		return new NoiseRouter(
			rule.apply(router.barrierNoise()),
			rule.apply(router.fluidLevelFloodednessNoise()),
			rule.apply(router.fluidLevelSpreadNoise()),
			rule.apply(router.lavaNoise()),
			rule.apply(router.temperature()),
			rule.apply(router.vegetation()),
			rule.apply(router.continents()),
			rule.apply(router.erosion()),
			rule.apply(router.depth()),
			rule.apply(router.ridges()),
			rule.apply(router.initialDensityWithoutJaggedness()),
			rule.apply(router.finalDensity()),
			rule.apply(router.veinToggle()),
			rule.apply(router.veinRidged()),
			rule.apply(router.veinGap())
		);
	}

	/** The router of a random state rewritten to work on the cube in world coordinates. The noises of the state stay. */
	public static NoiseRouter rewriteRouter(RandomState state, NoiseRouter router, SeamLayout layout) {
		DensityFunction.Visitor rule = cubeRule(
			state, layout.centerY, layout.radius, layout.radius, layout.surfaceY, layout.innerBedrockRadius, layout.deepslateDepth,
			layout.edgeRounding(), layout.land(), false
		);
		SeamDensity.FaceVisitor preview = new SeamDensity.FaceVisitor(layout, true, rule);
		return map(router, fn -> fn.mapAll(preview));
	}

	/**
	 * Rewrites a density function to work on the cube in world coordinates. The visitor sees each node after its children.
	 * 2D noise, such as the climate, is read on the surface of the cube at {@code surfaceNoiseRadius}. With
	 * {@code squareFloor}, gradients that end below {@link #SQUARE_FLOOR_TOP} measure height from the unrounded cube.
	 * The function must already hold the noises of {@code state}.
	 */
	public static DensityFunction.Visitor cubeRule(
		RandomState state, int centerY, int radiusBlocks, int surfaceNoiseRadius, int surfaceY, int innerBedrockRadius, int deepslateDepth, int rounding,
		int land, boolean squareFloor
	) {
		boolean lithosphere = !squareFloor && (Platform.INSTANCE.isModLoaded("mr_lithosphere") || Platform.INSTANCE.isModLoaded("lithosphere"));
		return new DensityFunction.Visitor() {
			@Override
			public DensityFunction apply(DensityFunction fn) {
				// A column cache reads its input once per column, at Y 0. On the cube the 2D noises change with the height
				// near an edge, and storage Y 0 is deep under the surface.
				if (fn instanceof DensityFunctions.Marker marker
					&& (marker.type() == DensityFunctions.Marker.Type.FlatCache || marker.type() == DensityFunctions.Marker.Type.Cache2D)) {
					if (lithosphere && marker.type() == DensityFunctions.Marker.Type.FlatCache) {
						return marker;
					}
					return marker.wrapped();
				}
				if (fn instanceof DensityFunctions.HolderHolder holder) {
					return holder.function().value();
				}
				if (fn.getClass().getName().equals(TECTONIC_NOISE)) {
					DensityFunction noise = tectonicNoise(fn, centerY, surfaceNoiseRadius, rounding, land);
					if (noise != null) {
						return noise;
					}
				}
				// Lithosphere fades its tallest peaks into air above Y 500. End the fade one noise cell below the ceiling.
				if (lithosphere && fn instanceof DensityFunctions.YClampedGradient gradient && gradient.fromY() >= CubePlanetMath.BUILD_TOP_Y) {
					int top = CubePlanetMath.BUILD_TOP_Y - 8;
					fn = DensityFunctions.yClampedGradient(top - (gradient.toY() - gradient.fromY()), top, gradient.fromValue(), gradient.toValue());
				}
				return transformNode(
					state, fn, centerY, radiusBlocks, surfaceNoiseRadius, surfaceY, innerBedrockRadius, deepslateDepth, rounding, land, squareFloor
				);
			}
		};
	}

	/**
	 * The 2D noise of Tectonic: {@code noise(x * scale + shiftX, 0, z * scale + shiftZ) * multiplier + offset}. It is
	 * not a vanilla noise, so the cube rule did not read it on the cube surface. Each face read it at its own storage
	 * X and Z, the faces did not meet, and on the side faces it ran in stripes.
	 */
	private static final String TECTONIC_NOISE = "dev.worldgen.tectonic.worldgen.densityfunction.ConfigNoise";

	/** The cube version of a Tectonic noise, or null when the noise has a shape that this does not know. */
	private static @Nullable DensityFunction tectonicNoise(DensityFunction fn, int centerY, int surfaceNoiseRadius, int rounding, int land) {
		try {
			Map<String, Object> parts = new HashMap<>();
			for (RecordComponent component : fn.getClass().getRecordComponents()) {
				parts.put(component.getName(), component.getAccessor().invoke(fn));
			}
			if (!(parts.get("noise") instanceof DensityFunction.NoiseHolder noise)) {
				return null;
			}
			DensityFunction shiftX = (DensityFunction) parts.get("shiftX");
			DensityFunction shiftZ = (DensityFunction) parts.get("shiftZ");
			DensityFunction shiftY = shiftX instanceof CubeShiftNoiseFunction cube
				? new CubeShiftNoiseFunction(cube.offsetNoise(), ShiftAxis.Y, centerY, surfaceNoiseRadius, rounding)
				: DensityFunctions.zero();
			DensityFunction surface = new CubeSurfaceNoiseFunction(
				noise, ((Number) parts.get("scale")).doubleValue(), shiftX, shiftY, shiftZ, centerY, surfaceNoiseRadius, rounding, land,
				surfaceOnly(shiftX) && surfaceOnly(shiftY) && surfaceOnly(shiftZ)
			);
			return DensityFunctions.add(
				DensityFunctions.mul(surface, DensityFunctions.constant(((Number) parts.get("multiplier")).doubleValue())),
				DensityFunctions.constant(((Number) parts.get("offset")).doubleValue())
			);
		} catch (ReflectiveOperationException | ClassCastException | NullPointerException e) {
			return null;
		}
	}

	private static DensityFunction transformNode(
		RandomState state,
		DensityFunction fn,
		int centerY,
		int radiusBlocks,
		int surfaceNoiseRadius,
		int surfaceY,
		int innerBedrockRadius,
		int deepslateDepth,
		int rounding,
		int land,
		boolean squareFloor
	) {
		if (fn instanceof DensityFunctions.ShiftedNoise sn && sn.yScale() == 0.0) {
			// The 2D noises read their Y shift as a constant. On the cube the Y of the surface point is one more axis.
			DensityFunction shiftY = sn.shiftX() instanceof CubeShiftNoiseFunction cube && sn.shiftY() instanceof DensityFunctions.Constant
				? new CubeShiftNoiseFunction(cube.offsetNoise(), ShiftAxis.Y, centerY, surfaceNoiseRadius, rounding)
				: sn.shiftY();
			return new CubeSurfaceNoiseFunction(
				sn.noise(),
				sn.xzScale(),
				sn.shiftX(),
				shiftY,
				sn.shiftZ(),
				centerY,
				surfaceNoiseRadius,
				rounding,
				land,
				surfaceOnly(sn.shiftX()) && surfaceOnly(shiftY) && surfaceOnly(sn.shiftZ())
			);
		}

		if (fn instanceof DensityFunctions.Noise noise && noise.yScale() == 0.0) {
			DensityFunction zero = DensityFunctions.zero();
			return new CubeSurfaceNoiseFunction(noise.noise(), noise.xzScale(), zero, zero, zero, centerY, surfaceNoiseRadius, rounding, land, true);
		}

		if (fn instanceof DensityFunctions.ShiftA shift) {
			return new CubeShiftNoiseFunction(shift.offsetNoise(), ShiftAxis.X, centerY, surfaceNoiseRadius, rounding);
		}
		if (fn instanceof DensityFunctions.ShiftB shift) {
			return new CubeShiftNoiseFunction(shift.offsetNoise(), ShiftAxis.Z, centerY, surfaceNoiseRadius, rounding);
		}

		// The slide over the world bottom fades the density to a solid constant: solid + gradient * (inner - solid). Over a
		// patch it fades to air instead.
		if (fn instanceof DensityFunctions.MulOrAdd add && add.specificType() == DensityFunctions.MulOrAdd.Type.ADD
			&& add.input() instanceof DensityFunctions.Ap2 mul && mul.type() == DensityFunctions.TwoArgumentSimpleFunction.Type.MUL
			&& mul.argument1() instanceof CubeRadialGradientFunction slide && slide.fromCoordinate() == -64 && slide.toCoordinate() == -40
			&& mul.argument2() instanceof DensityFunctions.MulOrAdd inner && inner.specificType() == DensityFunctions.MulOrAdd.Type.ADD
			&& inner.argument() == -add.argument()) {
			DensityFunction floor = new CubeCoreFloorFunction(
				(float) add.argument(), centerY, innerBedrockRadius + CoreCavern.BEDROCK_TOP, coreFloorNoise(state)
			);
			return DensityFunctions.lerp(slide, floor, inner.input());
		}

		if (fn instanceof DensityFunctions.YClampedGradient gf) {
			return new CubeRadialGradientFunction(
				gf.fromY(),
				gf.toY(),
				(float) gf.fromValue(),
				(float) gf.toValue(),
				centerY,
				radiusBlocks,
				surfaceY,
				innerBedrockRadius,
				deepslateDepth,
				rounding,
				squareFloor && Math.max(gf.fromY(), gf.toY()) <= SQUARE_FLOOR_TOP
			);
		}

		return fn;
	}

	private static NormalNoise coreFloorNoise(RandomState state) {
		return NormalNoise.create(
			state.getOrCreateRandomFactory(ResourceLocation.fromNamespaceAndPath("cubism", "core_patches")).fromHashOf("noise"),
			new NormalNoise.NoiseParameters(PATCH_OCTAVE, 1.0, 1.0, 1.0)
		);
	}

	/** A codec for a function that never goes to disk. */
	static <T extends DensityFunction> KeyDispatchDataCodec<T> unsaved(T fn) {
		return KeyDispatchDataCodec.of(MapCodec.unit(fn));
	}

	/** The height above the square cube along the axis of the face, which is the height in storage. */
	private static double squareCubeDistance(int x, int y, int z, int r) {
		return Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) - r;
	}

	/**
	 * The highest vanilla Y of the floor gradient of the Nether. The rounded cube lies outside the square one, so on a
	 * rounded floor the ground near an edge sinks under storage Y 0, and lava floods the bedrock there. A square floor
	 * keeps the ground at the bedrock, and the roof still bends over each edge.
	 */
	private static final int SQUARE_FLOOR_TOP = 64;

	public enum ShiftAxis {
		X, Y, Z
	}

	public record CubeSurfaceNoiseFunction(
		DensityFunction.NoiseHolder noise,
		double scale,
		DensityFunction shiftX,
		DensityFunction shiftY,
		DensityFunction shiftZ,
		int centerY,
		int radiusBlocks,
		int rounding,
		int land,
		/** True when the shifts also depend only on the surface point, so that the whole value does. */
		boolean surfaceShifts,
		ThreadLocal<SurfaceCache> cache
	) implements DensityFunction {
		public CubeSurfaceNoiseFunction(
			DensityFunction.NoiseHolder noise, double scale, DensityFunction shiftX, DensityFunction shiftY, DensityFunction shiftZ, int centerY,
			int radiusBlocks, int rounding, int land, boolean surfaceShifts
		) {
			this(noise, scale, shiftX, shiftY, shiftZ, centerY, radiusBlocks, rounding, land, surfaceShifts, ThreadLocal.withInitial(SurfaceCache::new));
		}

		@Override
		public double compute(FunctionContext context) {
			double[] surface = new double[3];
			int x = context.blockX();
			int y = context.blockY();
			int z = context.blockZ();
			CubePlanetMath.roundedCubeSurfacePoint(x, y - this.centerY, z, this.radiusBlocks, this.rounding, surface);
			if (this.surfaceShifts) {
				return this.cache.get().get(context, surface, this::value);
			}
			return this.value(context, surface);
		}

		private float value(FunctionContext context, double[] surface) {
			double nx = surface[0] * this.scale + this.shiftX.compute(context);
			double ny = surface[1] * this.scale + this.shiftY.compute(context);
			double nz = surface[2] * this.scale + this.shiftZ.compute(context);
			float value = (float) this.noise.getValue(nx, ny, nz);
			boolean continentalness = this.noise.noiseData().is(Noises.CONTINENTALNESS) || this.noise.noiseData().is(Noises.CONTINENTALNESS_LARGE);
			return continentalness ? CubeDensityFunctions.land(value, this.land) + edgeLandBias(surface, this.radiusBlocks, this.rounding) : value;
		}

		@Override
		public void fillArray(double[] array, ContextProvider provider) {
			provider.fillAllDirectly(array, this);
		}

		@Override
		public DensityFunction mapAll(Visitor visitor) {
			NoiseHolder noise = visitor.visitNoise(this.noise);
			DensityFunction shiftX = this.shiftX.mapAll(visitor);
			DensityFunction shiftY = this.shiftY.mapAll(visitor);
			DensityFunction shiftZ = this.shiftZ.mapAll(visitor);
			if (noise.equals(this.noise) && shiftX == this.shiftX && shiftY == this.shiftY && shiftZ == this.shiftZ) {
				return visitor.apply(this);
			}
			return visitor.apply(new CubeSurfaceNoiseFunction(
				noise, this.scale, shiftX, shiftY, shiftZ, this.centerY, this.radiusBlocks, this.rounding, this.land, this.surfaceShifts
			));
		}

		@Override
		public double minValue() {
			return this.land == 0 ? -this.maxValue() : -this.maxValue() - 1.0;
		}

		@Override
		public double maxValue() {
			return this.noise.maxValue() + (this.land == 0 ? 0.0 : 1.0);
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return unsaved(this);
		}
	}

	/** A shift that is a cube shift noise or a constant, under any caches, depends only on the surface point. */
	private static boolean surfaceOnly(DensityFunction fn) {
		DensityFunction f = fn;
		while (f instanceof DensityFunctions.MarkerOrMarked marker) {
			f = marker.wrapped();
		}
		return f instanceof CubeShiftNoiseFunction || f instanceof DensityFunctions.Constant;
	}

	private interface SurfaceValue {
		float get(DensityFunction.FunctionContext context, double[] surface);
	}

	/**
	 * Values of one function by surface point, for one thread. A face column has one surface point outside the rounding
	 * of an edge, and vanilla reads its 2D noise once per column. Sampled per position, as for each 4-block section
	 * of the biomes, these noises took a quarter of the generation time. Each slot keeps the last point that hashed to it.
	 */
	static final class SurfaceCache {
		private static final int SLOTS = 2048;
		/** Surface points closer than this share a value. Along a face column they differ only by rounding errors. */
		private static final double SAME_POINT = 1.0e-6;
		private final double[] points = new double[SLOTS * 3];
		private final float[] values = new float[SLOTS];

		SurfaceCache() {
			Arrays.fill(this.points, Double.NaN);
		}

		float get(DensityFunction.FunctionContext context, double[] surface, SurfaceValue value) {
			long hash = Math.round(surface[0] * 4.0) * 0x9E3779B97F4A7C15L
				^ Math.round(surface[1] * 4.0) * 0xC2B2AE3D27D4EB4FL
				^ Math.round(surface[2] * 4.0) * 0x165667B19E3779F9L;
			int slot = (int) (hash >>> 40) & (SLOTS - 1);
			int at = slot * 3;
			if (Math.abs(this.points[at] - surface[0]) < SAME_POINT && Math.abs(this.points[at + 1] - surface[1]) < SAME_POINT
				&& Math.abs(this.points[at + 2] - surface[2]) < SAME_POINT) {
				return this.values[slot];
			}
			float result = value.get(context, surface);
			this.points[at] = surface[0];
			this.points[at + 1] = surface[1];
			this.points[at + 2] = surface[2];
			this.values[slot] = result;
			return result;
		}
	}

	/** Continentalness under -0.19 is sea, and over -0.11 is land. */
	private static final float ALL_SEA_CENTER = -0.62F;
	private static final float ALL_SEA_TOP = -0.22F;
	private static final float ALL_LAND_CENTER = 0.5F;
	private static final float ALL_LAND_BOTTOM = 0.05F;
	/** How much of the variation of the noise stays at the ends of the setting, so that the floor and the hills are not flat. */
	private static final float END_VARIATION = 0.4F;

	/**
	 * Continentalness for the land setting, from -100 to 100. At an end every value is sea or land, with some of the
	 * variation of the noise, which also keeps deep and shallow sea. Between, the noise moves toward that end by the
	 * share of the setting, so that only the most inland ground stays land on a mostly sea cube.
	 */
	public static float land(float value, int land) {
		if (land == 0) {
			return value;
		}
		float end = land < 0
			? Math.min(ALL_SEA_TOP, value * END_VARIATION + ALL_SEA_CENTER)
			: Math.max(ALL_LAND_BOTTOM, value * END_VARIATION + ALL_LAND_CENTER);
		return Mth.lerp(Math.abs(land) / 100.0F, value, end);
	}

	/**
	 * How far continentalness rises at an edge. Inland starts near 0.03 and oceans are under -0.19. Off for now, so
	 * that the seed alone decides the terrain. A setting for edge gravity can bring it back.
	 */
	private static final float EDGE_LAND_BIAS = 0.0f;
	/** How far the edge bias reaches into a face beyond the rounded shoulder, in blocks. */
	private static final int EDGE_LAND_WIDTH = 48;

	/**
	 * Raises continentalness near the cube edges. The ground of the rounded shoulder sinks below the face plane, and
	 * a sea there coats the slope as a thin sheet that bends over the edge. With the bias, shoulders are land, and
	 * the sea gathers toward the face centers, a mild version of the bowl that real cube gravity would make.
	 */
	private static float edgeLandBias(double[] surface, double r, int rounding) {
		double ax = Math.abs(surface[0]);
		double ay = Math.abs(surface[1]);
		double az = Math.abs(surface[2]);
		// The distance to the nearest edge, along the face: the largest coordinate is the face axis, the next is the edge.
		double second = Math.max(Math.min(ax, ay), Math.min(Math.max(ax, ay), az));
		double width = rounding + EDGE_LAND_WIDTH;
		double t = Mth.clamp(1.0 - (r - second) / width, 0.0, 1.0);
		return (float) (EDGE_LAND_BIAS * t * t * (3.0 - 2.0 * t));
	}

	public record CubeShiftNoiseFunction(
		DensityFunction.NoiseHolder offsetNoise,
		ShiftAxis axis,
		int centerY,
		int radiusBlocks,
		int rounding,
		ThreadLocal<SurfaceCache> cache
	) implements DensityFunction {
		public CubeShiftNoiseFunction(DensityFunction.NoiseHolder offsetNoise, ShiftAxis axis, int centerY, int radiusBlocks, int rounding) {
			this(offsetNoise, axis, centerY, radiusBlocks, rounding, ThreadLocal.withInitial(SurfaceCache::new));
		}

		@Override
		public double compute(FunctionContext context) {
			double[] surface = new double[3];
			CubePlanetMath.roundedCubeSurfacePoint(
				context.blockX(), context.blockY() - this.centerY, context.blockZ(), this.radiusBlocks, this.rounding, surface
			);
			return this.cache.get().get(context, surface, (c, point) -> this.value(point));
		}

		private float value(double[] surface) {
			double sx = surface[0] * 0.25;
			double sy = surface[1] * 0.25;
			double sz = surface[2] * 0.25;

			double raw = switch (this.axis) {
				case X -> this.offsetNoise.getValue(sx, sy, sz);
				case Y -> this.offsetNoise.getValue(sy, sz, sx);
				case Z -> this.offsetNoise.getValue(sz, sx, sy);
			};
			return (float) (raw * 4.0);
		}

		@Override
		public void fillArray(double[] array, ContextProvider provider) {
			provider.fillAllDirectly(array, this);
		}

		@Override
		public DensityFunction mapAll(Visitor visitor) {
			NoiseHolder noise = visitor.visitNoise(this.offsetNoise);
			return visitor.apply(noise.equals(this.offsetNoise)
				? this
				: new CubeShiftNoiseFunction(noise, this.axis, this.centerY, this.radiusBlocks, this.rounding));
		}

		@Override
		public double minValue() {
			return -this.maxValue();
		}

		@Override
		public double maxValue() {
			return this.offsetNoise.maxValue() * 4.0;
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return unsaved(this);
		}
	}

	/** Where this noise is above {@link #PATCH_THRESHOLD}, the bottom slide fades to air, and the bedrock cube is open to the caves. */
	private static final double PATCH_THRESHOLD = 0.22;
	private static final double PATCH_FADE = 0.1;
	private static final int PATCH_OCTAVE = -7;
	/** A bedrock face narrower than this gets finer patches, so that a small cube has some of each. */
	private static final double PATCH_MIN_FACE_WIDTH = 256.0;
	/** The density that the slide fades to in a patch. Positive is solid. */
	private static final float PATCH_DENSITY = -0.4f;

	/**
	 * The density that the bottom slide fades to. It is the solid constant of vanilla, and in the patches of a noise it
	 * is {@link #PATCH_DENSITY}. The noise is read at the point of the bedrock cube under the position, in cube coordinates,
	 * so it is the same on every face, whole across a diagonal, and does not change with the height.
	 */
	public record CubeCoreFloorFunction(float solid, int centerY, int bedrockHalf, NormalNoise noise) implements DensityFunction.SimpleFunction {
		@Override
		public double compute(FunctionContext context) {
			double half = this.bedrockHalf;
			double scale = Math.max(1.0, PATCH_MIN_FACE_WIDTH / (2.0 * half));
			int x = context.blockX();
			int dy = context.blockY() - this.centerY;
			int z = context.blockZ();
			double k = scale * half / Math.max(1, Math.max(Math.abs(x), Math.max(Math.abs(dy), Math.abs(z))));
			float patch = Mth.clamp((float) ((this.noise.getValue(x * k, dy * k, z * k) - PATCH_THRESHOLD) / PATCH_FADE), 0.0f, 1.0f);
			return this.solid + patch * (PATCH_DENSITY - this.solid);
		}

		@Override
		public double minValue() {
			return Math.min(PATCH_DENSITY, this.solid);
		}

		@Override
		public double maxValue() {
			return Math.max(PATCH_DENSITY, this.solid);
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return unsaved(this);
		}
	}

	public record CubeRadialGradientFunction(
		int fromCoordinate,
		int toCoordinate,
		float fromValue,
		float toValue,
		int centerY,
		int radiusBlocks,
		int surfaceY,
		int innerBedrockRadius,
		int deepslateDepth,
		int rounding,
		boolean squareFloor
	) implements DensityFunction.SimpleFunction {
		@Override
		public double compute(FunctionContext context) {
			int x = context.blockX();
			int y = context.blockY();
			int z = context.blockZ();
			int r = this.radiusBlocks;
			int core = r - this.innerBedrockRadius;
			float surface = this.surfaceY;
			float height = (float) (this.squareFloor
				? squareCubeDistance(x, y - this.centerY, z, r)
				: CubePlanetMath.roundedCubeDistance(x, y - this.centerY, z, r, this.rounding));
			// The crust down to the inner bedrock takes the 128 vanilla heights below the surface, band by band.
			float vanillaY = height >= 0.0f ? surface + height
				: height <= -core ? surface - 128.0f
				: surface - CubePlanetMath.vanillaDepth(-height, this.deepslateDepth, core);

			float t = Mth.clamp((vanillaY - this.fromCoordinate) / (float) (this.toCoordinate - this.fromCoordinate), 0.0f, 1.0f);
			return this.fromValue + t * (this.toValue - this.fromValue);
		}

		@Override
		public double minValue() {
			return Math.min(this.fromValue, this.toValue);
		}

		@Override
		public double maxValue() {
			return Math.max(this.fromValue, this.toValue);
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return unsaved(this);
		}
	}
}
