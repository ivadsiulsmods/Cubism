package dev.cubism.mixin.worldgen;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.cube.SeamLayout;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NoiseBasedChunkGenerator.class)
public abstract class ChunkGeneratorBiomesMixin {
	/**
	 * A chunk samples its biomes from its {@link SeamLayout#generationFloor}, and the cleared part under it takes the
	 * biomes of the lowest sampled row. Past the flat square of a face, every height of a column reads the climate at
	 * another surface point, and the climate under the floor was most of the biome work of the wide face regions.
	 */
	@WrapOperation(
		method = "doCreateBiomes",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;fillBiomesFromNoise(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;)V")
	)
	private void cubism$biomesFromGenerationFloor(ChunkAccess chunk, BiomeResolver resolver, Climate.Sampler sampler, Operation<Void> original) {
		SeamLayout layout = SeamLayout.of((ChunkGenerator) (Object) this);
		int floor = layout == null ? Integer.MIN_VALUE : layout.generationFloor(chunk.getPos());
		int from = QuartPos.fromBlock(floor);
		int top = QuartPos.fromBlock(chunk.getMaxBuildHeight());
		if (floor == Integer.MIN_VALUE || from <= QuartPos.fromBlock(chunk.getMinBuildHeight())) {
			original.call(chunk, resolver, sampler);
			return;
		}
		int lowest = Math.min(from, top - 1);
		int minX = QuartPos.fromBlock(chunk.getPos().getMinBlockX());
		int minZ = QuartPos.fromBlock(chunk.getPos().getMinBlockZ());
		// Each column under the floor repeats its lowest sampled biome, so it is sampled once.
		@SuppressWarnings("unchecked")
		Holder<Biome>[] lowestRow = new Holder[16];
		original.call(chunk, (BiomeResolver) (x, y, z, climate) -> {
			if (y >= lowest) {
				return resolver.getNoiseBiome(x, y, z, climate);
			}
			int column = ((x - minX) & 3) * 4 + ((z - minZ) & 3);
			Holder<Biome> biome = lowestRow[column];
			if (biome == null) {
				biome = resolver.getNoiseBiome(x, lowest, z, climate);
				lowestRow[column] = biome;
			}
			return biome;
		}, sampler);
	}
}
