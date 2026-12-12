package dev.cubism.client.mixin.render;

import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ItemPickupParticle;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The picked up item flies from where it was drawn to the player. An item across a seam is stored in another region,
 * so it flew through the storage between the regions and was not seen. It starts at its place in the region of the
 * player.
 */
@Mixin(ItemPickupParticle.class)
public abstract class ItemPickupParticleMixin {
	@Shadow @Final private Entity itemEntity;

	@Inject(
		method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;Lnet/minecraft/client/renderer/RenderBuffers;Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;)V",
		at = @At("TAIL")
	)
	private void cubism$startInPlayerRegion(
		EntityRenderDispatcher entityRenderDispatcher, RenderBuffers buffers, ClientLevel level, Entity itemEntity, Entity target, Vec3 speedVector, CallbackInfo ci
	) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return;
		}
		int from = SeamInteraction.regionFace(layout, this.itemEntity.getX(), this.itemEntity.getZ());
		int to = SeamInteraction.regionFace(layout, target.getX(), target.getZ());
		if (from < 0 || to < 0 || from == to) {
			return;
		}
		Vec3 start = SeamInteraction.move(layout.motion(from, to), new Vec3(this.itemEntity.getX(), this.itemEntity.getY(), this.itemEntity.getZ()));
		this.itemEntity.setPos(start.x, start.y, start.z);
	}
}
