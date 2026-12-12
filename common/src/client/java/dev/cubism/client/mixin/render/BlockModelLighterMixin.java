package dev.cubism.client.mixin.render;

import dev.cubism.client.render.CubeShade;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** The shade of block faces over a rounded edge in the vanilla renderer. See {@link CubeShade}. */
@Mixin(ModelBlockRenderer.class)
public abstract class BlockModelLighterMixin {
	@ModifyArgs(
		method = {"renderModelFaceFlat", "renderModelFaceAO"},
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/ModelBlockRenderer;putQuadData(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;FFFFIIIII)V"
		)
	)
	private void cubism$shadeOverEdge(Args args) {
		BlockAndTintGetter level = args.get(0);
		BlockPos pos = args.get(2);
		BakedQuad quad = args.get(5);
		Direction direction = quad.getDirection();
		boolean shade = quad.isShade();
		// The brightness of the face already holds the vanilla shade, so it is scaled to the shade over the edge.
		float scale = CubeShade.shade(level, pos, direction, shade) / level.getShade(direction, shade);
		for (int i = 6; i < 10; i++) {
			float brightness = args.get(i);
			args.set(i, brightness * scale);
		}
	}
}
