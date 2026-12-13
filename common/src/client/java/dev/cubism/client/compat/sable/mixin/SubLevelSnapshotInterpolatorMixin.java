package dev.cubism.client.compat.sable.mixin;

import dev.cubism.client.SeamClient;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.network.client.SubLevelSnapshotInterpolator.Snapshot;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The server moves a sub-level to the next face when its pose crosses a seam, and the snapshots that Sable interpolates
 * between still lie on the old face. The snapshots are carried to the face of the new one, or the sub-level glides
 * across the storage between the faces.
 */
@Mixin(targets = "dev.ryanhcode.sable.network.client.SubLevelSnapshotInterpolator", remap = false)
public abstract class SubLevelSnapshotInterpolatorMixin {
	@Shadow @Final public ObjectArrayList<Snapshot> buffer;

	@Inject(method = "receiveSnapshot", at = @At("HEAD"))
	private void cubism$carryBufferAcrossSeam(int gameTick, Pose3dc pose, CallbackInfo ci) {
		SeamLayout layout = SeamClient.layout;
		if (layout == null) {
			return;
		}
		int face = SeamInteraction.regionFace(layout, pose.position().x(), pose.position().z());
		if (face < 0) {
			return;
		}
		synchronized (this.buffer) {
			for (int i = 0; i < this.buffer.size(); i++) {
				Snapshot snapshot = this.buffer.get(i);
				Pose3dc old = snapshot.pose();
				int from = SeamInteraction.regionFace(layout, old.position().x(), old.position().z());
				if (from < 0 || from == face) {
					continue;
				}
				Pose3d moved = new Pose3d(old);
				SableSeams.carry(layout.motion(from, face), moved);
				this.buffer.set(i, new Snapshot(snapshot.gameTick(), moved));
			}
		}
	}
}
