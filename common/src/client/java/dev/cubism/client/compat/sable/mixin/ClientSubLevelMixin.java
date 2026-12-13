package dev.cubism.client.compat.sable.mixin;

import dev.cubism.client.SeamClient;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.compat.sable.mixin.SubLevelAccessor;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sable draws a sub-level between its last pose and its current one. When the current pose has moved to the next face,
 * the last pose is carried to that face too, or the drawn sub-level crosses the storage between the faces for a frame.
 */
@Mixin(targets = "dev.ryanhcode.sable.sublevel.ClientSubLevel", remap = false)
public abstract class ClientSubLevelMixin {
	@Inject(method = "tick", at = @At("TAIL"))
	private void cubism$carryLastPoseAcrossSeam(CallbackInfo ci) {
		SeamLayout layout = SeamClient.layout;
		if (layout == null) {
			return;
		}
		ClientSubLevel self = (ClientSubLevel) (Object) this;
		Pose3d last = ((SubLevelAccessor) self).cubism$lastPose();
		Pose3d now = self.logicalPose();
		int from = SeamInteraction.regionFace(layout, last.position().x, last.position().z);
		int to = SeamInteraction.regionFace(layout, now.position().x, now.position().z);
		if (from >= 0 && to >= 0 && from != to) {
			SableSeams.carry(layout.motion(from, to), last);
		}
	}
}
