package dev.cubism.client.compat.sodium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.client.compat.sodium.SeamFaces;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class RenderSectionManagerMixin {
	/** The visits of the sections follow right after this call. {@link SectionCollectorMixin} measures them with this distance. */
	@WrapOperation(method = "createTerrainRenderList", at = @At(value = "INVOKE",
		target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;getSearchDistance()F"))
	private float cubism$keepSearchDistance(RenderSectionManager manager, Operation<Float> original) {
		float distance = original.call(manager);
		SeamFaces.setSearchDistance(distance);
		return distance;
	}
}
