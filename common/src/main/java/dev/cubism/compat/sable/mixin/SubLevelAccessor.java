package dev.cubism.compat.sable.mixin;

import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the pose and bounds of the previous tick of a sub-level so seam crossings update them together. */
@Mixin(value = SubLevel.class, remap = false)
public interface SubLevelAccessor {
	@Accessor("lastPose")
	Pose3d cubism$lastPose();

	@Accessor("globalBounds")
	BoundingBox3d cubism$globalBounds();

	@Accessor("lastGlobalBounds")
	BoundingBox3d cubism$lastGlobalBounds();
}
