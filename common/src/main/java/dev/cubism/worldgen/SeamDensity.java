package dev.cubism.worldgen;

import dev.cubism.cube.SeamLayout;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;

/**
 * Makes a density function work in storage coordinates. The cube rewrite of {@link CubeDensityFunctions} runs
 * first. Then every node that reads coordinates (noises and gradients) gets the storage-to-cube remap of
 * {@link SeamLayout}. All other nodes stay in storage coordinates, so interpolation cells, the top-surface search
 * and structure terrain adaptation work in the upright face frame, the same as in a vanilla world.
 */
public final class SeamDensity {
	/** Some mod noises visit only their children. Give them the face frame when they return from mapAll. */
	public record FaceVisitor(SeamLayout layout, boolean preview, DensityFunction.Visitor rule) implements DensityFunction.Visitor {
		@Override
		public DensityFunction apply(DensityFunction fn) {
			DensityFunction mapped = this.rule.apply(fn);
			if (mapped instanceof DensityFunctions.Marker marker && marker.type() == DensityFunctions.Marker.Type.FlatCache) {
				return this.preview ? marker.wrapped() : new ColumnCache(marker.wrapped(), this.layout, ThreadLocal.withInitial(Samples::new));
			}
			return mapped;
		}

		public DensityFunction blend(DensityFunction fn) {
			return new FaceBlend(fn, this.layout, this.preview);
		}
	}

	private final SeamLayout layout;
	private final DensityFunction.Visitor cubeRule;
	/**
	 * Wraps each node that reads its position. The visitor sees a node after its children, so a wrapped node can hold
	 * wrapped children. A wrapper that gets a cube position passes it on unchanged, which gives the subtree under the
	 * outermost wrapper one cube position.
	 */
	private final DensityFunction.Visitor remapRule;

	private DensityFunction remap(DensityFunction fn) {
		if (fn instanceof ToCube || fn instanceof FaceBlend) {
			return fn;
		}
		// The terrain noise snaps to steps 8 blocks apart along its Y axis, which vanilla hides between the layers
		// of its cells. Read in cube coordinates, that axis runs along the ground of the four side faces, and each step
		// showed as a band across the terrain. The top face reads the same values in its frame as in the cube frame.
		if (fn instanceof BlendedNoise || stretchedNoise(fn)) {
			return new FaceBlend(fn, this.layout, false);
		}
		return readsCoordinates(fn) ? new ToCube(fn, this.layout) : fn;
	}

	public SeamDensity(RandomState state, SeamLayout layout) {
		this.layout = layout;
		this.remapRule = new FaceVisitor(layout, false, this::remap);
		// The floor of the Nether is a cube 128 blocks across at the smallest size, while the climate of vanilla changes
		// over hundreds of blocks: read at the floor, all six faces got one or two biomes. Halfway up the cave, a block of
		// the cube is a block of the climate map, as in vanilla.
		int surfaceNoiseRadius = layout.nether ? layout.radius + layout.openHeight / 2 : layout.radius;
		this.cubeRule = CubeDensityFunctions.cubeRule(
			state, layout.centerY, layout.radius, surfaceNoiseRadius, layout.surfaceY, layout.innerBedrockRadius, layout.deepslateDepth,
			layout.edgeRounding(), layout.land(), layout.nether
		);
	}

	public DensityFunction rewrite(DensityFunction fn) {
		return fn.mapAll(this.cubeRule).mapAll(this.remapRule);
	}

	/** Lithosphere reuses whole mountain and river calculations at every height of a column. */
	static final class Samples {
		final long[] positions = new long[128];
		final double[] values = new double[128];
	}

	record ColumnCache(DensityFunction input, SeamLayout layout, ThreadLocal<Samples> samples) implements DensityFunction {
		@Override
		public double compute(FunctionContext context) {
			int x = context.blockX();
			int y = context.blockY();
			int z = context.blockZ();
			if (context instanceof CubeContext) {
				return this.input.compute(context);
			}
			// Away from the diagonal, every height projects to the same point on the upright face.
			int lateral = Math.max(Math.abs(x - this.layout.offsetX(this.layout.faceIndexAt(x))), Math.abs(z));
			if (lateral < this.layout.radius - this.layout.edgeRounding() && y - this.layout.centerY >= lateral + FaceBlend.BLEND) {
				y = this.layout.surfaceY + FaceBlend.BLEND;
			}
			long key = BlockPos.asLong(x, y, z);
			Samples cache = this.samples.get();
			int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 57);
			if (key != 0 && cache.positions[slot] == key) {
				return cache.values[slot];
			}
			double value = this.input.compute(context);
			cache.positions[slot] = key;
			cache.values[slot] = value;
			return value;
		}

		@Override
		public void fillArray(double[] array, ContextProvider provider) {
			provider.fillAllDirectly(array, this);
		}

		@Override
		public DensityFunction mapAll(Visitor visitor) {
			DensityFunction mapped = this.input.mapAll(visitor);
			return visitor.apply(mapped == this.input ? this : new ColumnCache(mapped, this.layout, this.samples));
		}

		@Override
		public double minValue() {
			return this.input.minValue();
		}

		@Override
		public double maxValue() {
			return this.input.maxValue();
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return CubeDensityFunctions.unsaved(this);
		}
	}

	/** A position in cube coordinates, which the wrappers under the first one pass on unchanged. */
	record CubeContext(int blockX, int blockY, int blockZ, Blender getBlender) implements DensityFunction.FunctionContext {
	}

	/**
	 * A 3D noise that is stretched along Y, such as the noises of the caves, the aquifers and the ore veins. Read in cube
	 * coordinates, its Y axis is horizontal on the four side faces and upside down on the bottom face, so caves would lie
	 * along the up of the planet and not along the up of the face. It needs the face frame, as {@link FaceBlend} gives it.
	 * A noise with equal scales has no direction, and one with shifts that read the position is not remapped by this rule.
	 */
	private static boolean stretchedNoise(DensityFunction fn) {
		return fn instanceof DensityFunctions.Noise noise
			&& noise.yScale() != 0.0
			&& noise.yScale() != noise.xzScale();
	}

	/** Nodes that sample their position directly. Their children get the same, already remapped, position. */
	private static boolean readsCoordinates(DensityFunction fn) {
		return fn instanceof DensityFunctions.Noise
			|| fn instanceof DensityFunctions.ShiftedNoise
			|| fn instanceof DensityFunctions.ShiftNoise
			|| fn instanceof DensityFunctions.YClampedGradient
			|| fn instanceof DensityFunctions.EndIslandDensityFunction
			|| fn instanceof DensityFunctions.WeirdScaledSampler
			|| fn instanceof BlendedNoise
			|| fn instanceof CubeDensityFunctions.CubeSurfaceNoiseFunction
			|| fn instanceof CubeDensityFunctions.CubeShiftNoiseFunction
			|| fn instanceof CubeDensityFunctions.CubeRadialGradientFunction
			|| fn instanceof CubeDensityFunctions.CubeCoreFloorFunction;
	}

	record ToCube(DensityFunction input, SeamLayout layout) implements DensityFunction {
		@Override
		public double compute(FunctionContext context) {
			if (context instanceof CubeContext) {
				return this.input.compute(context);
			}
			int x = context.blockX();
			int[] cube = new int[3];
			this.layout.toCube(this.layout.faceIndexAt(x), x, context.blockY(), context.blockZ(), cube);
			return this.input.compute(new CubeContext(cube[0], cube[1], cube[2], context.getBlender()));
		}

		@Override
		public void fillArray(double[] array, ContextProvider provider) {
			provider.fillAllDirectly(array, this);
		}

		@Override
		public DensityFunction mapAll(Visitor visitor) {
			DensityFunction input = this.input.mapAll(visitor);
			return visitor.apply(input == this.input ? this : new ToCube(input, this.layout));
		}

		@Override
		public double minValue() {
			return this.input.minValue();
		}

		@Override
		public double maxValue() {
			return this.input.maxValue();
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return CubeDensityFunctions.unsaved(this);
		}
	}

	/**
	 * A stretched 3D noise or the terrain noise, read in the storage frame of each face, where its vertical axis is the up
	 * of the face. In cube coordinates, the noise is stretched along the cube Y axis, which is horizontal on four faces.
	 * Within {@link #BLEND} of a diagonal, the noise of the faces on both sides is mixed, so terrain goes on across the edge.
	 */
	record FaceBlend(DensityFunction input, SeamLayout layout, boolean preview) implements DensityFunction {
		/** The blend ends where one axis of the cube position is this much larger than the next. */
		static final int BLEND = 16;

		@Override
		public double compute(FunctionContext context) {
			if (context instanceof CubeContext) {
				return this.input.compute(context);
			}
			int[] cube = new int[3];
			if (this.preview) {
				cube[0] = context.blockX();
				cube[1] = context.blockY();
				cube[2] = context.blockZ();
			} else {
				this.layout.toCube(this.layout.faceIndexAt(context.blockX()), context.blockX(), context.blockY(), context.blockZ(), cube);
			}
			int[] relative = {cube[0], cube[1] - this.layout.centerY, cube[2]};
			int largest = Math.max(Math.abs(relative[0]), Math.max(Math.abs(relative[1]), Math.abs(relative[2])));
			if (!this.preview && largest - secondLargest(relative) >= BLEND) {
				return this.input.compute(context);
			}
			int[] storage = new int[3];
			double sum = 0.0;
			int weights = 0;
			for (int axis = 0; axis < 3; axis++) {
				int weight = BLEND - (largest - Math.abs(relative[axis]));
				if (weight <= 0) {
					continue;
				}
				Direction face = Direction.fromAxisAndDirection(
					Direction.Axis.VALUES[axis], relative[axis] >= 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE
				);
				this.layout.toStorage(SeamLayout.indexOf(face), cube[0], cube[1], cube[2], storage);
				sum += weight * this.input.compute(new DensityFunction.SinglePointContext(storage[0], storage[1], storage[2]));
				weights += weight;
			}
			return sum / weights;
		}

		private static int secondLargest(int[] relative) {
			int a = Math.abs(relative[0]);
			int b = Math.abs(relative[1]);
			int c = Math.abs(relative[2]);
			return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
		}

		@Override
		public void fillArray(double[] array, ContextProvider provider) {
			provider.fillAllDirectly(array, this);
		}

		@Override
		public DensityFunction mapAll(Visitor visitor) {
			DensityFunction input = this.input.mapAll(visitor);
			return visitor.apply(input == this.input ? this : new FaceBlend(input, this.layout, this.preview));
		}

		@Override
		public double minValue() {
			return this.input.minValue();
		}

		@Override
		public double maxValue() {
			return this.input.maxValue();
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return CubeDensityFunctions.unsaved(this);
		}
	}
}
