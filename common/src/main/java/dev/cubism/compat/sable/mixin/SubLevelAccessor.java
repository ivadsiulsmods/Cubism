package dev.cubism.compat.sable.mixin;

import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the pose of the previous tick of a sub-level, which Sable differences against its current pose for velocity. */
@Mixin(value = SubLevel.class, remap = false)
public interface SubLevelAccessor {
	@Accessor("lastPose")
	Pose3d cubism$lastPose();
}
