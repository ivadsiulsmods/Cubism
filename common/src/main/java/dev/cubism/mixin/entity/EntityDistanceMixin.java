package dev.cubism.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.cube.SeamLayout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

// Above Sable, which overwrites the distance methods
@Mixin(value = Entity.class, priority = 1100)
public abstract class EntityDistanceMixin {
	@Shadow private Level level;
	@Shadow private Vec3 position;

	/*
	 * Distances measure across seams: a point or an entity of another face region counts where it shows, next to
	 * this entity, not where it is stored hundreds of blocks away. Mob targeting, despawning and natural spawning all
	 * read distances through these methods.
	 */
	@ModifyReturnValue(method = "distanceToSqr(DDD)D", at = @At("RETURN"))
	private double cubism$pointDistanceAcrossSeams(
		double distance, @Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 1) double y, @Local(argsOnly = true, ordinal = 2) double z
	) {
		Vec3 self = this.cubism$positionInRegionOf(x, z);
		return self == null ? distance : self.distanceToSqr(x, y, z);
	}

	@ModifyReturnValue(method = "distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D", at = @At("RETURN"))
	private double cubism$vectorDistanceAcrossSeams(double distance, @Local(argsOnly = true) Vec3 pos) {
		Vec3 self = this.cubism$positionInRegionOf(pos.x, pos.z);
		return self == null ? distance : self.distanceToSqr(pos);
	}

	@ModifyReturnValue(method = "distanceTo(Lnet/minecraft/world/entity/Entity;)F", at = @At("RETURN"))
	private float cubism$entityDistanceAcrossSeams(float distance, @Local(argsOnly = true) Entity entity) {
		Vec3 self = this.cubism$positionInRegionOf(entity.getX(), entity.getZ());
		return self == null ? distance : (float) self.distanceTo(entity.position());
	}

	@ModifyReturnValue(method = "closerThan(Lnet/minecraft/world/entity/Entity;D)Z", at = @At("RETURN"))
	private boolean cubism$closerAcrossSeams(boolean closer, @Local(argsOnly = true) Entity other, @Local(argsOnly = true) double distance) {
		Vec3 self = this.cubism$positionInRegionOf(other.getX(), other.getZ());
		return self == null ? closer : self.closerThan(other.position(), distance);
	}

	/** This entity moved into the face region of {@code (x, z)}, or null when it is already in that region. */
	@Unique
	private @Nullable Vec3 cubism$positionInRegionOf(double x, double z) {
		SeamLayout layout = SeamLayout.of(this.level);
		int[] m = layout == null ? null : SeamInteraction.regionMotion(layout, this.position.x, this.position.z, x, z);
		return m == null ? null : SeamInteraction.move(m, this.position);
	}
}
