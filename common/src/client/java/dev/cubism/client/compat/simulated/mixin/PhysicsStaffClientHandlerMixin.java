package dev.cubism.client.compat.simulated.mixin;

import dev.cubism.client.SeamClient;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffClientHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the Creative Physics Staff's held orientation in the player's current Cubism region when grabbing a sub-level
 * across a seam or crossing a seam while dragging. Stops the drag cleanly if the player or sub-level changes dimension.
 */
@Mixin(value = PhysicsStaffClientHandler.class, remap = false)
public abstract class PhysicsStaffClientHandlerMixin {
	@Shadow
	private PhysicsStaffClientHandler.ClientDragSession dragSession;

	@Shadow
	private double clampDistance(double distance) {
		throw new AssertionError();
	}

	@Shadow
	private void stopDragging() {
		throw new AssertionError();
	}

	@Unique
	private int cubism$dragPlayerRegion = -1;

	@Inject(method = "startDraggingSubLevel", at = @At("TAIL"))
	private void cubism$alignStartDragAcrossSeam(
		SubLevel subLevel, BlockPos localBlockPos, LocalPlayer player, InteractionHand hand, CallbackInfo ci
	) {
		SeamLayout layout = SeamClient.layout;
		if (layout == null || this.dragSession == null) {
			this.cubism$dragPlayerRegion = -1;
			return;
		}
		int playerRegion = SeamInteraction.regionFace(layout, player.getX(), player.getZ());
		Vector3d subPos = subLevel.logicalPose().position();
		int subRegion = SeamInteraction.regionFace(layout, subPos.x, subPos.z);
		this.cubism$dragPlayerRegion = playerRegion;
		if (playerRegion >= 0 && subRegion >= 0 && subRegion != playerRegion) {
			int[] m = layout.motion(subRegion, playerRegion);
			this.dragSession.dragOrientation().premul(SableSeams.turn(m));
			Vec3 worldAnchor = subLevel.logicalPose().transformPosition(JOMLConversion.toMojang(this.dragSession.dragLocalAnchor()));
			Vec3 foldedAnchor = SeamInteraction.move(m, worldAnchor);
			this.dragSession.setDistance(this.clampDistance(player.getEyePosition().distanceTo(foldedAnchor)));
		}
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void cubism$carryDragAcrossPlayerSeam(CallbackInfo ci) {
		if (this.dragSession == null) {
			this.cubism$dragPlayerRegion = -1;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || this.dragSession.dragSubLevel().getLevel() != mc.level) {
			this.stopDragging();
			this.cubism$dragPlayerRegion = -1;
			return;
		}
		SeamLayout layout = SeamClient.layout;
		if (layout == null) {
			this.cubism$dragPlayerRegion = -1;
			return;
		}
		int playerRegion = SeamInteraction.regionFace(layout, player.getX(), player.getZ());
		if (this.cubism$dragPlayerRegion >= 0 && playerRegion >= 0 && playerRegion != this.cubism$dragPlayerRegion) {
			this.dragSession.dragOrientation().premul(SableSeams.turn(layout.motion(this.cubism$dragPlayerRegion, playerRegion)));
		}
		this.cubism$dragPlayerRegion = playerRegion;
	}
}
