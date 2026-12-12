package dev.cubism.compat.sable.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.seam.SeamCrossing;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps entities stored inside Sable's off-world sub-level plots out of Cubism's seam crossing pass. */
@Mixin(value = SeamCrossing.class, remap = false)
public abstract class SeamCrossingSableMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isPassenger()Z"))
	private static boolean cubism$skipSubLevelPlotEntities(boolean passenger, @Local Entity entity) {
		return passenger || SableSeams.inSubLevelPlot(entity);
	}
}
