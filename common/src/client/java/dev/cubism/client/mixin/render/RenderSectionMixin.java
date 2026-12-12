package dev.cubism.client.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.client.debug.LoadTraceClient;
import dev.cubism.client.render.SeamRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A section of the vanilla view area that moves to another position gives its mesh to the seam renderer, and back. */
@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class RenderSectionMixin {
	@Shadow @Final BlockPos.MutableBlockPos origin;

	@Inject(method = "setOrigin", at = @At("HEAD"))
	private void cubism$handMeshToSeam(int x, int y, int z, CallbackInfo ci) {
		LoadTraceClient.count("vanilla.sectionMoved");
		SeamRenderer.onVanillaSectionMoving((SectionRenderDispatcher.RenderSection) (Object) this, SectionPos.asLong(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(y), SectionPos.blockToSectionCoord(z)));
	}

	@Inject(method = "setOrigin", at = @At("TAIL"))
	private void cubism$takeMeshFromSeam(int x, int y, int z, CallbackInfo ci) {
		SeamRenderer.onVanillaSectionMoved((SectionRenderDispatcher.RenderSection) (Object) this);
	}

	/** The compile and resort tasks sort translucent quads from the camera in the frame of the face of the section. */
	@WrapOperation(
		method = "createVertexSorting",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;getCameraPosition()Lnet/minecraft/world/phys/Vec3;")
	)
	private Vec3 cubism$sortInFace(SectionRenderDispatcher dispatcher, Operation<Vec3> original) {
		return SeamRenderer.sortCamera(original.call(dispatcher), SectionPos.asLong(this.origin));
	}
}
