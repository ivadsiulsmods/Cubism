package dev.cubism.client.compat.iris.mixin;

import dev.cubism.client.compat.iris.IrisFaceUniforms;
import net.caffeinemc.mods.sodium.client.gl.shader.GlProgram;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkShaderInterface;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives a folded face the frame of its own face in the terrain program of the pack, see {@link IrisFaceUniforms}. Iris
 * puts its program in place of the one of Sodium and writes its uniforms when Sodium sets up the program for a pass.
 */
@Mixin(value = ShaderChunkRenderer.class, remap = false)
public abstract class IrisChunkProgramMixin {
	@Shadow protected GlProgram<ChunkShaderInterface> activeProgram;

	@Inject(method = "begin", at = @At("TAIL"))
	private void cubism$faceFrame(TerrainRenderPass pass, CallbackInfo ci) {
		IrisFaceUniforms.onSetup(this.activeProgram.handle());
	}
}
