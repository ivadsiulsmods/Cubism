package dev.cubism.mixin.worldgen;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.cube.SeamLayout;
import dev.cubism.worldgen.CubeSea;
import dev.cubism.worldgen.SeamRandomState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The aquifer of a chunk of a cube goes through {@link CubeSea}, for the terrain and for the caves. The noise column of
 * a structure (one cell across) keeps the vanilla aquifer.
 */
@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {
	@ModifyExpressionValue(
		method = "<init>",
		at = {
			@At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer;createDisabled(Lnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"),
			@At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer;create(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/levelgen/NoiseRouter;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;IILnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;")
		}
	)
	private Aquifer cubism$cubeSea(
		Aquifer aquifer,
		@Local(argsOnly = true, ordinal = 0) int cellCountXZ,
		@Local(argsOnly = true) RandomState random,
		@Local(argsOnly = true) NoiseGeneratorSettings settings,
		@Local(argsOnly = true) Aquifer.FluidPicker fluids
	) {
		SeamLayout layout = ((SeamRandomState) (Object) random).cubism$layout();
		return layout == null || cellCountXZ <= 1 ? aquifer : CubeSea.wrap(aquifer, layout, fluids, settings.seaLevel());
	}
}
