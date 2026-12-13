package dev.cubism.client.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.client.render.SeamRenderer;
import dev.cubism.seam.SeamContact;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hooks in the vanilla terrain setup and draw, which Sodium replaces with methods of its own. Mixin lets a mixin inject
 * into a method that another mixin replaced only when its priority is higher, and there these calls are gone.
 */
@Mixin(value = LevelRenderer.class, priority = 1100)
public abstract class LevelRendererTerrainMixin {
	/** Mods draw at the stage of a terrain layer once a frame, after the vanilla draw, not again for each face. */
	@WrapOperation(
		method = "renderSectionLayer",
		at = @At(
			value = "INVOKE",
			target = "Lnet/neoforged/neoforge/client/ClientHooks;dispatchRenderStage(Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/LevelRenderer;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;ILnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;)V"
		),
		require = 0
	)
	private void cubism$stageOnce(
		RenderType renderType, LevelRenderer levelRenderer, Matrix4f modelView, Matrix4f projection, int renderTick, Camera camera, Frustum frustum,
		Operation<Void> original
	) {
		if (!SeamRenderer.drawingSeams()) {
			original.call(renderType, levelRenderer, modelView, projection, renderTick, camera, frustum);
		}
	}

	/**
	 * A spectator with the eye in a solid block draws without occlusion culling, and sees the caves through the rock.
	 * Past the diagonal, the storage of the camera face is air and the rock there is the rock of the next face, so
	 * culling came back on within a block or two of an edge and the far caves disappeared.
	 */
	@WrapOperation(
		method = "setupRender",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
		require = 0
	)
	private BlockState cubism$eyeBlockAcrossSeam(ClientLevel level, BlockPos pos, Operation<BlockState> original) {
		return SeamContact.touched(level, pos, original.call(level, pos));
	}
}
