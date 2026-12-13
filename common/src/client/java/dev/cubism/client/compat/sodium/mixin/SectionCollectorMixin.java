package dev.cubism.client.compat.sodium.mixin;

import dev.cubism.client.compat.sodium.SeamFaces;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SectionCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sodium draws the sections in a cylinder about the camera, upright in the frame of the manager. For a folded face that
 * frame is turned against the camera face, so its cylinder reaches past the one of the camera face near an edge. The
 * occlusion culler and the tree that Sodium walks while the camera is outside the height of the level, as it is for
 * most folded faces, both hand their sections to this visit.
 */
@Mixin(value = SectionCollector.class, remap = false)
public abstract class SectionCollectorMixin {
	@Inject(method = "visit(Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;)V", at = @At("HEAD"), cancellable = true)
	private void cubism$cylinderOfCameraFace(RenderSection section, CallbackInfo ci) {
		if (SeamFaces.outsideCameraCylinder(section.getChunkX(), section.getChunkY(), section.getChunkZ())) {
			ci.cancel();
		}
	}
}
