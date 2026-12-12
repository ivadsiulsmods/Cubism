package dev.cubism.compat.sable.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.sable.SableSeams;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import net.minecraft.world.level.Level;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Uses radial altitude above the cube surface when Sable evaluates air pressure in the space region. */
@Mixin(value = DimensionPhysicsData.class, remap = false)
public abstract class DimensionPhysicsDataMixin {
	@ModifyVariable(method = "getAirPressure", at = @At("HEAD"), argsOnly = true)
	private static Vector3dc cubism$spaceAltitude(Vector3dc pos, @Local(argsOnly = true) Level level) {
		return SableSeams.spaceAltitude(level, pos);
	}
}
