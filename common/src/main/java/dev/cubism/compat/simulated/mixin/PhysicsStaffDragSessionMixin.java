package dev.cubism.compat.simulated.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

/**
 * Keeps the Creative Physics Staff pulling smoothly across cube seams and into space. When the player and the dragged
 * sub-level sit in different Cubism regions, the staff target position and orientation are carried from the player's
 * region into the sub-level's region before the Rapier spring constraint reads them.
 */
@Mixin(targets = "dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler$DragSession", remap = false)
public abstract class PhysicsStaffDragSessionMixin {
	@Shadow
	@Final
	private UUID playerUUID;
	@Shadow
	@Final
	private ServerSubLevel subLevel;

	@WrapOperation(
		method = "attachConstraint",
		at = @At(
			value = "NEW",
			target = "(Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Quaterniondc;)Ldev/ryanhcode/sable/api/physics/constraint/FreeConstraintConfiguration;"
		)
	)
	private FreeConstraintConfiguration cubism$turnConstraintOrientation(
		Vector3dc bodyA, Vector3dc bodyB, Quaterniondc orientation, Operation<FreeConstraintConfiguration> original
	) {
		int[] m = this.cubism$playerToSubLevelMotion();
		if (m != null) {
			orientation = new Quaterniond(orientation).premul(SableSeams.turn(m));
		}
		return original.call(bodyA, bodyB, orientation);
	}

	@WrapOperation(
		method = "physicsTick",
		at = @At(
			value = "INVOKE",
			target = "Lorg/joml/Quaterniond;transformInverse(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;"
		)
	)
	private Vector3d cubism$carryGoalAcrossSeam(
		Quaterniond orientation, Vector3d localGoal, Operation<Vector3d> original
	) {
		int[] m = this.cubism$playerToSubLevelMotion();
		if (m != null) {
			SableSeams.moveInPlace(m, localGoal);
			return original.call(new Quaterniond(orientation).premul(SableSeams.turn(m)), localGoal);
		}
		return original.call(orientation, localGoal);
	}

	@Unique
	private int[] cubism$playerToSubLevelMotion() {
		SeamLayout layout = SeamLayout.of(this.subLevel.getLevel());
		if (layout == null) {
			return null;
		}
		Player player = this.subLevel.getLevel().getPlayerByUUID(this.playerUUID);
		if (player == null) {
			return null;
		}
		int playerRegion = SeamInteraction.regionFace(layout, player.getX(), player.getZ());
		Vector3d subPos = this.subLevel.logicalPose().position();
		int subRegion = SeamInteraction.regionFace(layout, subPos.x, subPos.z);
		if (playerRegion < 0 || subRegion < 0 || playerRegion == subRegion) {
			return null;
		}
		return layout.motion(playerRegion, subRegion);
	}
}
