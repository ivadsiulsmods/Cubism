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
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cosmonautics paints the planet of the overworld in deep space from one square of the world storage, sampled at a
 * fixed height, and puts the same texture on every face. On a cube, each cell of the texture reads the biome at the
 * surface of the face that it paints, see {@link CosmonauticsPlanet#atlasStorage}.
 */
@Mixin(targets = "dev.devce.rocketnautics.SkyDataHandler$DeepSpaceDataSquare", remap = false)
public abstract class DeepSpaceDataSquareMixin {
	@Shadow
	@Final
	SkyDataHandler this$0;
	@Unique
	private static final double CUBISM$CELL_SCALE = 512.0;
	@Shadow
	protected double diameter;
	@Shadow
	protected double centerX;
	@Shadow
	protected double centerZ;

	/** The square then reads cell (x, z) of the texture at the noise position (x, z), as 512 * (x - 128) / 128 + 512 = 4x. */
	@Inject(method = "getRenderData", at = @At("HEAD"))
	private void cubism$cellsOfTexture(CallbackInfoReturnable<?> cir) {
		if (CosmonauticsPlanet.layout(this.this$0.level) != null) {
			this.diameter = CUBISM$CELL_SCALE;
			this.centerX = CUBISM$CELL_SCALE;
			this.centerZ = CUBISM$CELL_SCALE;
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
		if (layout == null) {
			return original.call(source, x, y, z, sampler);
		}
		int[] storage = new int[3];
		CosmonauticsPlanet.atlasStorage(layout, x, z, storage);
		return original.call(source, storage[0] >> 2, layout.surfaceY >> 2, storage[2] >> 2, sampler);
	}
}
