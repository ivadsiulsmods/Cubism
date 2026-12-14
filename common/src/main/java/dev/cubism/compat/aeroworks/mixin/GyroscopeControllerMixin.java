package dev.cubism.compat.aeroworks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mred231.aeroworks.content.gyroscope.GyroscopeController;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Aligns Create: Aeroworks gyroscopes to the local gravity direction of a Cubism cube instead of flat storage +Y.
 * Over flat face interiors up stays +Y; over rounded edges it tilts smoothly so a stabilized ship pitches around the
 * edge without snapping at the seam; in local orbit it points radially away from the cube; and in weightless space
 * (past the exosphere or in zero-gravity dimensions such as Cosmonautics deep space) the target matches the ship's
 * current up so the gyroscope damps rotation without flipping the craft.
 */
@Mixin(value = GyroscopeController.class, remap = false)
public abstract class GyroscopeControllerMixin {
	@Unique
	private final Vector3d cubism$localUp = new Vector3d();

	@ModifyExpressionValue(
		method = "step",
		at = @At(
			value = "FIELD",
			target = "Lcom/mred231/aeroworks/content/gyroscope/GyroscopeController;WORLD_UP:Lorg/joml/Vector3dc;",
			ordinal = 0
		)
	)
	private Vector3dc cubism$localUpForYawAxis(Vector3dc worldUp, @Local(argsOnly = true) ServerSubLevel subLevel) {
		return this.cubism$targetUp(subLevel, worldUp);
	}

	@ModifyExpressionValue(
		method = "step",
		at = @At(
			value = "FIELD",
			target = "Lcom/mred231/aeroworks/content/gyroscope/GyroscopeController;WORLD_UP:Lorg/joml/Vector3dc;",
			ordinal = 2
		)
	)
	private Vector3dc cubism$localUpForError(Vector3dc worldUp, @Local(argsOnly = true) ServerSubLevel subLevel) {
		return this.cubism$targetUp(subLevel, worldUp);
	}

	@Unique
	private Vector3dc cubism$targetUp(ServerSubLevel subLevel, Vector3dc fallback) {
		SeamLayout layout = SeamLayout.of(subLevel.getLevel());
		if (layout == null) {
			if (DimensionPhysicsData.getGravity(subLevel.getLevel()).lengthSquared() < 1.0E-6) {
				return subLevel.logicalPose().orientation().transform(new Vector3d(0.0, 1.0, 0.0), this.cubism$localUp);
			}
			return fallback;
		}
		Vector3d pos = subLevel.logicalPose().position();
		int region = SeamInteraction.regionFace(layout, pos.x, pos.z);
		if (region < 0) {
			return fallback;
		}
		if (region == SeamLayout.SPACE) {
			Vec3 cube = layout.cubeOffset(SeamLayout.SPACE, pos.x, pos.y, pos.z);
			Vec3 pull = layout.gravity.spacePull(cube.x, cube.y, cube.z);
			if (pull == null || pull.lengthSqr() < 1.0E-6) {
				return subLevel.logicalPose().orientation().transform(new Vector3d(0.0, 1.0, 0.0), this.cubism$localUp);
			}
			return this.cubism$localUp.set(-pull.x, -pull.y, -pull.z).normalize();
		}
		Vec3 pull = layout.gravity.pullAt(pos.x, pos.y, pos.z, layout.gravity.turnRadius());
		if (pull == null || pull.lengthSqr() < 1.0E-6) {
			return fallback;
		}
		return this.cubism$localUp.set(-pull.x, -pull.y, -pull.z).normalize();
	}
}
