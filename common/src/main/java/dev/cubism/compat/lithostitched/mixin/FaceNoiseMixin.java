package dev.cubism.compat.lithostitched.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.cubism.worldgen.SeamDensity;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = {
	"dev.worldgen.lithostitched.impl.worldgen.densityfunction.AxisDensityFunction",
	"dev.worldgen.lithostitched.impl.worldgen.densityfunction.CellularDensityFunction",
	"dev.worldgen.lithostitched.impl.worldgen.densityfunction.FastNoiseDensityFunction"
}, remap = false)
public abstract class FaceNoiseMixin {
	@ModifyReturnValue(method = "mapAll", at = @At("RETURN"))
	private DensityFunction cubism$faceNoise(DensityFunction noise, DensityFunction.Visitor visitor) {
		return visitor instanceof SeamDensity.FaceVisitor face ? face.blend(noise) : noise;
	}
}
