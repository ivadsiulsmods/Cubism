package dev.cubism.mixin.worldgen;

import com.google.common.base.Suppliers;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.cubism.CubismMod;
import it.unimi.dsi.fastutil.shorts.ShortList;
import dev.cubism.core.CoreCavern;
import dev.cubism.worldgen.CubeSea;
import dev.cubism.worldgen.CubeSettings;
import dev.cubism.worldgen.FlatLayers;
import dev.cubism.worldgen.PlanetMap;
import dev.cubism.worldgen.structure.SeamFold;
import dev.cubism.cube.CubePlanetMath;
import dev.cubism.cube.SeamLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.DensityFunctions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.server.level.WorldGenRegion;
import org.apache.commons.lang3.mutable.MutableObject;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.blending.Blender;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Outside its wedge, a face region is first filled with the real cube terrain, so that surface rules, aquifers and
 * carvers near the wedge wall see the same neighbors as in the cube. When the terrain step is done, that space is
 * cleared, because it belongs to other faces.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin implements CubeSettings.Holder {
	@Shadow
	@Final
	@Mutable
	public static MapCodec<NoiseBasedChunkGenerator> CODEC;

	@Unique
	private @Nullable CubeSettings cubism$settings;

	@Unique
	private volatile @Nullable SeamLayout cubism$layout;

	/** The noise column of the overworld cube, lowered under a deep core, or null to compute it again. */
	@Unique
	private volatile @Nullable NoiseSettings cubism$column;

	/**
	 * The vanilla codec, with the cube settings as an optional field. The chunk generator registry takes the codec
	 * from this field after the class is initialized, so the registry gets this one.
	 */
	@Inject(method = "<clinit>", at = @At("TAIL"))
	private static void cubism$codecWithSettings(CallbackInfo ci) {
		CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource),
			NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(NoiseBasedChunkGenerator::generatorSettings),
			CubeSettings.CODEC.optionalFieldOf("cubism").forGetter(g -> Optional.ofNullable(((CubeSettings.Holder) (Object) g).cubism$settings()))
		).apply(i, i.stable((biomes, settings, cube) -> {
			NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(biomes, settings);
			((CubeSettings.Holder) (Object) generator).cubism$setSettings(cube.orElse(null));
			return generator;
		})));
	}

	@Override
	public @Nullable CubeSettings cubism$settings() {
		return this.cubism$settings;
	}

	@Override
	public void cubism$setSettings(@Nullable CubeSettings settings) {
		this.cubism$settings = settings;
		this.cubism$column = null;
	}

	/**
	 * Under a core deeper than the default column, terrain noise starts as low as the column of the world, which the
	 * dimension type of its layers sets. The cube keeps its noise settings, by which the mod finds the cube.
	 */
	@ModifyExpressionValue(
		method = {"iterateNoiseColumn", "fillFromNoise", "getGenDepth", "getMinY"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;noiseSettings()Lnet/minecraft/world/level/levelgen/NoiseSettings;")
	)
	private NoiseSettings cubism$deepColumn(NoiseSettings original) {
		NoiseSettings column = this.cubism$column;
		if (column == null) {
			CubeSettings settings = this.cubism$settings;
			int minY = settings == null || !((NoiseBasedChunkGenerator) (Object) this).generatorSettings().is(CubismMod.SEAM_SETTINGS)
				? original.minY()
				: Math.min(original.minY(), settings.columnMinY());
			column = minY == original.minY()
				? original
				: NoiseSettings.create(minY, original.height() + original.minY() - minY, original.noiseSizeHorizontal(), original.noiseSizeVertical());
			this.cubism$column = column;
		}
		return column;
	}

	/** The chunks of a cube fill from the deep column too, which {@link NoiseChunk#forChunk} reads from the settings. */
	@WrapOperation(
		method = "createNoiseChunk",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;forChunk(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/DensityFunctions$BeardifierOrMarker;Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;Lnet/minecraft/world/level/levelgen/blending/Blender;)Lnet/minecraft/world/level/levelgen/NoiseChunk;")
	)
	private NoiseChunk cubism$deepNoiseChunk(
		ChunkAccess chunk, RandomState random, DensityFunctions.BeardifierOrMarker beardifier, NoiseGeneratorSettings settings, Aquifer.FluidPicker fluids,
		Blender blender, Operation<NoiseChunk> original
	) {
		NoiseSettings column = this.cubism$deepColumn(settings.noiseSettings());
		if (column != settings.noiseSettings()) {
			settings = new NoiseGeneratorSettings(
				column, settings.defaultBlock(), settings.defaultFluid(), settings.noiseRouter(), settings.surfaceRule(), settings.spawnTarget(),
				settings.seaLevel(), settings.disableMobGeneration(), settings.aquifersEnabled(), settings.oreVeinsEnabled(), settings.useLegacyRandomSource()
			);
		}
		return original.call(chunk, random, beardifier, settings, fluids, blender);
	}

	@Override
	public @Nullable SeamLayout cubism$layout() {
		return this.cubism$layout;
	}

	@Override
	public void cubism$setLayout(@Nullable SeamLayout layout) {
		this.cubism$layout = layout;
	}

	@Shadow
	@Final
	@Mutable
	private Supplier<Aquifer.FluidPicker> globalFluidPicker;

	/**
	 * The vanilla sea is flat in each face frame. Next to an edge the rounded ground sinks under it, and the flat sea
	 * stops at the diagonal as a wall of water. In a seam world, the sea level of a column follows the rounded cube.
	 * The settings and the layout are known only when the first chunk generates, so the choice is made then.
	 * <p>
	 * Vanilla floods everything under storage Y -54 with lava, but the cube has its whole crust over the bedrock, so
	 * that would be the whole deep. In the overworld, lava lies only as a sea over the bedrock cube, away from its edges.
	 * Elsewhere the deep has the water rule of the sea, like the caves above -54 in vanilla. The rule reads the cube
	 * position, so a position that two faces can see gets the same answer from both.
	 */
	@Inject(method = "<init>", at = @At("TAIL"))
	private void cubism$roundedSea(CallbackInfo ci) {
		Supplier<Aquifer.FluidPicker> vanilla = this.globalFluidPicker;
		this.globalFluidPicker = Suppliers.memoize(() -> {
			Aquifer.FluidPicker picker = vanilla.get();
			NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) (Object) this;
			SeamLayout layout = SeamLayout.of(generator);
			if (layout == null) {
				return picker;
			}
			int seaLevel = generator.generatorSettings().value().seaLevel();
			BlockState fluid = generator.generatorSettings().value().defaultFluid();
			return (x, y, z) -> {
				Aquifer.FluidStatus status = picker.computeFluid(x, y, z);
				if (status.fluidType.is(Blocks.LAVA)) {
					if (layout.nether) {
						return status;
					}
					if (CubeSea.inLavaSea(layout, x, y, z)) {
						return new Aquifer.FluidStatus(layout.centerY + layout.innerBedrockRadius + CoreCavern.BEDROCK_TOP + CoreCavern.LAVA_SEA_HEIGHT + 1, status.fluidType);
					}
				}
				return new Aquifer.FluidStatus(layout.seaLevelAt(x, z, seaLevel), fluid);
			};
		});
	}

	/**
	 * Structures take their height from this column of the terrain density, before the space outside the wedge is
	 * cleared. Past an edge that space holds the next face, which stands as a wall up to the top of the cube, and a
	 * village placed on it floats in the sky of that face. The column reads air there, as the generated chunk does.
	 */
	@WrapOperation(
		method = "iterateNoiseColumn",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;getInterpolatedState()Lnet/minecraft/world/level/block/state/BlockState;")
	)
	private @Nullable BlockState cubism$airOutsideWedge(NoiseChunk noise, Operation<BlockState> original) {
		SeamLayout layout = SeamLayout.of((NoiseBasedChunkGenerator) (Object) this);
		if (layout != null && !layout.insideWedge(noise.blockX(), noise.blockY(), noise.blockZ())) {
			return Blocks.AIR.defaultBlockState();
		}
		return original.call(noise);
	}

	/**
	 * A structure is laid out on the flat plane of its face, and the plane past an edge is folded onto the neighbor
	 * face (see {@link SeamFold}). The ground of that part is the ground of the neighbor face at the folded column.
	 */
	@WrapMethod(method = "iterateNoiseColumn")
	private OptionalInt cubism$foldedColumn(
		LevelHeightAccessor heights, RandomState randomState, int x, int z, @Nullable MutableObject<NoiseColumn> column,
		@Nullable Predicate<BlockState> tester, Operation<OptionalInt> original
	) {
		SeamLayout layout = SeamLayout.of((NoiseBasedChunkGenerator) (Object) this);
		if (layout != null && !PlanetMap.SAMPLING.get()) {
			SeamFold.Fold fold = layout.foldOfColumn(x, z);
			if (fold != null) {
				return original.call(heights, randomState, fold.x(x, z), fold.z(x, z), column, tester);
			}
		}
		return original.call(heights, randomState, x, z, column, tester);
	}

	/** Space and the chunks past every face region have no terrain, see {@code SpaceChunksMixin}. */
	@Inject(method = "fillFromNoise", at = @At("HEAD"), cancellable = true)
	private void cubism$noTerrainInEmptyChunks(
		Blender blender, RandomState randomState, StructureManager structureManager, ChunkAccess chunk, CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir
	) {
		SeamLayout layout = SeamLayout.of((NoiseBasedChunkGenerator) (Object) this);
		if (layout != null && layout.emptyChunk(chunk.getPos())) {
			cir.setReturnValue(CompletableFuture.completedFuture(chunk));
		}
	}

	@Inject(method = "spawnOriginalMobs", at = @At("HEAD"), cancellable = true)
	private void cubism$noMobsInEmptyChunks(WorldGenRegion region, CallbackInfo ci) {
		SeamLayout layout = SeamLayout.of((NoiseBasedChunkGenerator) (Object) this);
		if (layout != null && layout.emptyChunk(region.getCenter())) {
			ci.cancel();
		}
	}

	@ModifyReturnValue(method = "fillFromNoise", at = @At("RETURN"))
	private CompletableFuture<ChunkAccess> cubism$clearOutsideWedge(CompletableFuture<ChunkAccess> future) {
		SeamLayout layout = SeamLayout.of((NoiseBasedChunkGenerator) (Object) this);
		if (layout == null) {
			return future;
		}
		return future.thenApply(chunk -> {
			if (layout.flat() != null) {
				fillFlat(chunk, layout, layout.flat());
			}
			clearOutsideWedge(chunk, layout);
			return chunk;
		});
	}

	/** A flat cube skips the surface rules and the caves: {@link #fillFlat} sets every block. */
	@Inject(
		method = {
			"buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
			"applyCarvers"
		},
		at = @At("HEAD"),
		cancellable = true
	)
	private void cubism$flatSkips(CallbackInfo ci) {
		SeamLayout layout = SeamLayout.of((NoiseBasedChunkGenerator) (Object) this);
		if (layout != null && layout.flat() != null) {
			ci.cancel();
		}
	}

	/** Sets every block of a flat cube by its depth, which also removes the water that the aquifer put above the ground. */
	private static void fillFlat(ChunkAccess chunk, SeamLayout layout, FlatLayers flat) {
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				if (!layout.inRegion(minX + x, minZ + z)) {
					continue;
				}
				for (int y = chunk.getMinBuildHeight(); y < (chunk.getMaxBuildHeight() - 1); y++) {
					BlockState state = flat.at(layout.depthAt(minX + x, y, minZ + z), layout.deepslateDepth, layout.coreDepth - CoreCavern.BEDROCK_TOP);
					LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
					if (section.getBlockState(x, y & 15, z) != state) {
						section.setBlockState(x, y & 15, z, state, false);
					}
				}
			}
		}
		EnumSet<Heightmap.Types> types = EnumSet.noneOf(Heightmap.Types.class);
		for (var entry : chunk.getHeightmaps()) {
			types.add(entry.getKey());
			chunk.setHeightmap(entry.getKey(), new long[entry.getValue().getRawData().length]);
		}
		Heightmap.primeHeightmaps(chunk, types);
	}

	/**
	 * The lowest storage Y of a column inside its wedge, or the top of the chunk. The wedge widens upward, so a column
	 * is outside up to some height and inside above it. That height is about the distance from the face middle, and the
	 * wedge test settles the ties of the diagonal.
	 */
	private static int wedgeBottom(ChunkAccess chunk, SeamLayout layout, int x, int z) {
		if (!layout.inRegion(x, z)) {
			return (chunk.getMaxBuildHeight() - 1) + 1;
		}
		int across = Math.max(Math.abs(x - layout.offsetX(layout.faceIndexAt(x))), Math.abs(z));
		int y = Math.clamp(layout.centerY + across, chunk.getMinBuildHeight(), (chunk.getMaxBuildHeight() - 1) + 1);
		while (y > chunk.getMinBuildHeight() && layout.insideWedge(x, y - 1, z)) {
			y--;
		}
		while (y <= (chunk.getMaxBuildHeight() - 1) && !layout.insideWedge(x, y, z)) {
			y++;
		}
		return y;
	}

	private static void clearOutsideWedge(ChunkAccess chunk, SeamLayout layout) {
		BlockState air = Blocks.AIR.defaultBlockState();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		boolean changed = false;
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int wedgeBottom = wedgeBottom(chunk, layout, minX + x, minZ + z);
				for (int y = chunk.getMinBuildHeight(); y < wedgeBottom; y++) {
					LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
					if (section.hasOnlyAir()) {
						y |= 15;
						continue;
					}
					if (!section.getBlockState(x, y & 15, z).isAir()) {
						section.setBlockState(x, y & 15, z, air, false);
						changed = true;
					}
				}
			}
		}
		// The aquifer queues fluid updates for cells that were just cleared, and those would turn to air after generation.
		ShortList[] queued = chunk.getPostProcessing();
		for (int i = 0; i < queued.length; i++) {
			if (queued[i] == null) {
				continue;
			}
			int sectionY = chunk.getSectionYFromSectionIndex(i);
			queued[i].removeIf((short packed) -> {
				BlockPos pos = ProtoChunk.unpackOffsetCoordinates(packed, sectionY, chunk.getPos());
				return !layout.insideWedge(pos.getX(), pos.getY(), pos.getZ());
			});
		}
		if (changed) {
			EnumSet<Heightmap.Types> types = EnumSet.noneOf(Heightmap.Types.class);
			for (var entry : chunk.getHeightmaps()) {
				types.add(entry.getKey());
				chunk.setHeightmap(entry.getKey(), new long[entry.getValue().getRawData().length]);
			}
			Heightmap.primeHeightmaps(chunk, types);
		}
	}
}
