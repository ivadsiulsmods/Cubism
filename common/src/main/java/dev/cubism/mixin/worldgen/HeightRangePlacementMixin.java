package dev.cubism.mixin.worldgen;

import dev.cubism.worldgen.VanillaHeights;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.heightproviders.HeightProvider;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

/**
 * A height range that the layers of the cube stretch gets more placements, and a squeezed one fewer, so that ores and
 * the other features in it keep their vanilla density.
 */
@Mixin(HeightRangePlacement.class)
public abstract class HeightRangePlacementMixin {
	@Shadow
	@Final
	private HeightProvider height;

	@Inject(method = "getPositions", at = @At("HEAD"), cancellable = true)
	private void cubism$keepDensity(PlacementContext context, RandomSource random, BlockPos origin, CallbackInfoReturnable<Stream<BlockPos>> cir) {
		float stretch = VanillaHeights.stretch(this.height, context);
		// The vanilla layers stretch nothing, and the random sequence of the chunk then stays as in vanilla.
		if (stretch == 1.0F) {
			return;
		}
		int count = (int) stretch;
		if (random.nextFloat() < stretch - count) {
			count++;
		}
		Stream.Builder<BlockPos> builder = Stream.builder();
		for (int i = 0; i < count; i++) {
			builder.add(origin.atY(this.height.sample(random, context)));
		}
		cir.setReturnValue(builder.build());
	}
}
