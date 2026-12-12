package dev.cubism.mixin.worldgen;

import dev.cubism.cube.SeamLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.MonsterRoomFeature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A dungeon whose spawner falls outside its wedge does not generate. The wedge refuses the spawner, so vanilla logged
 * "Failed to fetch mob spawner entity", and the cut dungeon was undone after it, see {@code FeatureTransaction}.
 */
@Mixin(MonsterRoomFeature.class)
public abstract class MonsterRoomFeatureMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void cubism$spawnerInWedge(FeaturePlaceContext<NoneFeatureConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
		SeamLayout layout = SeamLayout.of(context.level().getLevel());
		BlockPos origin = context.origin();
		if (layout != null && !layout.insideWedge(origin.getX(), origin.getY(), origin.getZ())) {
			cir.setReturnValue(false);
		}
	}
}
