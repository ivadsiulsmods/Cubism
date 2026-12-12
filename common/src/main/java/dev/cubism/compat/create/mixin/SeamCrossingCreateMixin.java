package dev.cubism.compat.create.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.create.CreateAnchors;
import dev.cubism.seam.SeamCrossing;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps anchored Create contraptions, seats, super glue and blueprints on the face they belong to. */
@Mixin(value = SeamCrossing.class, remap = false)
public abstract class SeamCrossingCreateMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isPassenger()Z"))
	private static boolean cubism$skipAnchored(boolean passenger, @Local Entity entity) {
		return passenger || CreateAnchors.isAnchored(entity);
	}
}
