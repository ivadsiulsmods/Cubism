package dev.cubism.client.compat.sable.mixin;

import dev.cubism.client.SeamClient;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.compat.sable.mixin.SubLevelAccessor;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamCrossing;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps Sable sub-levels visible across cube seams and smooth when they cross them.
 *
 * <p>On a crossing, the previous pose, bounds and a local player standing on the sub-level move to the new face in the
 * same tick so the client never interpolates across storage space or sends a mismatched face position. When drawn,
 * {@code renderPose} folds sub-levels on neighboring faces (or across the space handoff) into the camera's face.
 */
@Mixin(targets = "dev.ryanhcode.sable.sublevel.ClientSubLevel", remap = false)
public abstract class ClientSubLevelMixin {
	@Shadow
	@Final
	private Pose3d renderPose;
	@Shadow
	@Final
	private BoundingBox3d sweptBounds;
	@Shadow
	private float lastRenderPosePartialTick;

	@Unique
	private int cubism$foldedRegion = -2;

	@Inject(method = "tick", at = @At("TAIL"))
	private void cubism$carryLastPoseAcrossSeam(CallbackInfo ci) {
		SeamLayout layout = SeamClient.layout;
		if (layout == null) {
			return;
		}
		ClientSubLevel self = (ClientSubLevel) (Object) this;
		SubLevelAccessor accessor = (SubLevelAccessor) self;
		Pose3d last = accessor.cubism$lastPose();
		Pose3d now = self.logicalPose();
		int from = SeamInteraction.regionFace(layout, last.position().x, last.position().z);
		int to = SeamInteraction.regionFace(layout, now.position().x, now.position().z);
		if (from >= 0 && to >= 0 && from != to) {
			int[] m = layout.motion(from, to);
			SableSeams.carry(m, last);
			BoundingBox3d bounds = accessor.cubism$globalBounds();
			accessor.cubism$lastGlobalBounds().set(bounds);
			this.sweptBounds.set(bounds);
			this.cubism$foldedRegion = -2;
			this.cubism$carryLocalPlayer(layout, self, from, to, m);
		}
	}

	@Inject(method = "renderPose()Ldev/ryanhcode/sable/companion/math/Pose3dc;", at = @At("HEAD"))
	private void cubism$invalidateNoArgOnCameraRegionChange(CallbackInfoReturnable<Pose3dc> cir) {
		this.cubism$syncCameraRegion();
	}

	@Inject(method = "renderPose(F)Ldev/ryanhcode/sable/companion/math/Pose3dc;", at = @At("HEAD"))
	private void cubism$invalidateOnCameraRegionChange(float partialTick, CallbackInfoReturnable<Pose3dc> cir) {
		this.cubism$syncCameraRegion();
	}

	@Unique
	private void cubism$syncCameraRegion() {
		SeamLayout layout = SeamClient.layout;
		int camRegion = layout == null ? -1 : cubism$cameraRegion(layout);
		if (camRegion != this.cubism$foldedRegion) {
			this.lastRenderPosePartialTick = -1.0F;
			this.cubism$foldedRegion = camRegion;
		}
	}

	@Inject(method = "renderPose(F)Ldev/ryanhcode/sable/companion/math/Pose3dc;", at = @At("RETURN"))
	private void cubism$foldRenderPoseToCameraFace(float partialTick, CallbackInfoReturnable<Pose3dc> cir) {
		SeamLayout layout = SeamClient.layout;
		int camRegion = this.cubism$foldedRegion;
		if (layout == null || camRegion < 0) {
			return;
		}
		Vector3d p = this.renderPose.position();
		int subRegion = SeamInteraction.regionFace(layout, p.x, p.z);
		if (subRegion >= 0 && subRegion != camRegion
			&& (layout.sharesSeam(subRegion, camRegion) || camRegion == SeamLayout.SPACE || subRegion == SeamLayout.SPACE)) {
			SableSeams.carry(layout.motion(subRegion, camRegion), this.renderPose);
		}
	}

	@Unique
	private void cubism$carryLocalPlayer(SeamLayout layout, ClientSubLevel self, int from, int to, int[] m) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || player.isPassenger()
			|| Sable.HELPER.getTrackingSubLevel(player) != self
			|| SeamInteraction.regionFace(layout, player.getX(), player.getZ()) != from) {
			return;
		}
		SeamCrossing.Turned turned = SeamCrossing.turned(layout, player, to);
		Vec3 at = SeamCrossing.turnedFeet(m, player, player.position());
		player.setPos(at.x, at.y, at.z);
		player.xo = at.x;
		player.yo = at.y;
		player.zo = at.z;
		player.xOld = at.x;
		player.yOld = at.y;
		player.zOld = at.z;
		player.setDeltaMovement(turned.velocity());
		player.setYRot(turned.yRot());
		player.setXRot(turned.xRot());
		player.yRotO = turned.yRot();
		player.xRotO = turned.xRot();
		player.yHeadRot = turned.yRot();
		player.yHeadRotO = turned.yRot();
	}

	@Unique
	private static int cubism$cameraRegion(SeamLayout layout) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gameRenderer == null || mc.level == null) {
			return -1;
		}
		Camera camera = mc.gameRenderer.getMainCamera();
		if (camera == null) {
			return -1;
		}
		Vec3 pos = camera.getPosition();
		return SeamInteraction.regionFace(layout, pos.x, pos.z);
	}
}
