package dev.cubism.compat.rocketnautics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.cubism.cube.SeamLayout;
import dev.devce.rocketnautics.SkyDataHandler;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cosmonautics paints the planet of the overworld in deep space from one square of the world storage, sampled at a
 * fixed height. On a cube, the square covers the storage of the face on the top, and the biomes are sampled at the
 * surface of the cube.
 */
@Mixin(targets = "dev.devce.rocketnautics.SkyDataHandler$DeepSpaceDataSquare", remap = false)
public abstract class DeepSpaceDataSquareMixin {
	@Shadow
	@Final
	SkyDataHandler this$0;
	@Shadow
	protected double diameter;
	@Shadow
	protected double centerX;
	@Shadow
	protected double centerZ;

	@Inject(method = "getRenderData", at = @At("HEAD"))
	private void cubism$squareOfCube(CallbackInfoReturnable<?> cir) {
		SeamLayout layout = CosmonauticsPlanet.layout(this.this$0.level);
		if (layout != null) {
			this.diameter = layout.radius;
			this.centerX = layout.offsetX(0);
			this.centerZ = 0.0;
		}
	}

	@WrapOperation(
		method = "getRenderData",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/biome/BiomeSource;getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;"
		)
	)
	private Holder<Biome> cubism$surfaceBiome(
		BiomeSource source,
		int x,
		int y,
		int z,
		Climate.Sampler sampler,
		Operation<Holder<Biome>> original
	) {
		SeamLayout layout = CosmonauticsPlanet.layout(this.this$0.level);
		return original.call(source, x, layout == null ? y : layout.surfaceY >> 2, z, sampler);
	}
}
