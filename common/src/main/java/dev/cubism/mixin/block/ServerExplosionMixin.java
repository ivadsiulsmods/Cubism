package dev.cubism.mixin.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.cube.SeamLayout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.Map;

/**
 * An explosion next to a seam hurts and pushes the entities that show across it. Positions of those entities move
 * into the region of the explosion, and the push turns back into the region of each entity. Blocks across the seam
 * break through the server reads and writes of {@link LevelMixin}.
 */
@Mixin(Explosion.class)
public abstract class ServerExplosionMixin {
	@Shadow @Final private Level level;
	@Shadow @Final private double x;
	@Shadow @Final private double y;
	@Shadow @Final private double z;

	@WrapOperation(
		method = "explode",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;")
	)
	private List<Entity> cubism$entitiesAcrossSeams(Level level, @Nullable Entity except, AABB box, Operation<List<Entity>> original) {
		SeamLayout layout = SeamLayout.of(level);
		return layout == null ? original.call(level, except, box)
			: SeamInteraction.acrossSeams(layout, this.x, this.z, box, area -> original.call(level, except, area));
	}

	@WrapOperation(
		method = "explode",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D")
	)
	private double cubism$distanceInEntityRegion(Entity entity, Vec3 center, Operation<Double> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		return original.call(entity, layout == null ? center : SeamInteraction.intoRegionOf(layout, center, entity.getX(), entity.getZ()));
	}

	@WrapOperation(
		method = "explode",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getX()D")
	)
	private double cubism$entityXInExplosionRegion(Entity entity, Operation<Double> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		if (layout == null) {
			return original.call(entity);
		}
		return SeamInteraction.intoRegionOf(layout, entity.position(), this.x, this.z).x;
	}

	@WrapOperation(
		method = "explode",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getY()D")
	)
	private double cubism$entityYInExplosionRegion(Entity entity, Operation<Double> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		if (layout == null) {
			return original.call(entity);
		}
		return SeamInteraction.intoRegionOf(layout, entity.position(), this.x, this.z).y;
	}

	@WrapOperation(
		method = "explode",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getEyeY()D")
	)
	private double cubism$entityEyeYInExplosionRegion(Entity entity, Operation<Double> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		if (layout == null) {
			return original.call(entity);
		}
		return SeamInteraction.intoRegionOf(layout, entity.getEyePosition(), this.x, this.z).y;
	}

	@WrapOperation(
		method = "explode",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getZ()D")
	)
	private double cubism$entityZInExplosionRegion(Entity entity, Operation<Double> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		if (layout == null) {
			return original.call(entity);
		}
		return SeamInteraction.intoRegionOf(layout, entity.position(), this.x, this.z).z;
	}

	@WrapOperation(method = "explode", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Explosion;getSeenPercent(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)F"))
	private float cubism$exposureInEntityRegion(Vec3 center, Entity entity, Operation<Float> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		return original.call(layout == null ? center : SeamInteraction.intoRegionOf(layout, center, entity.getX(), entity.getZ()), entity);
	}

	// The rays from the entity to the center pass the diagonal, where the blocks are read from their owner face.
	@WrapOperation(method = "getSeenPercent", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
	private static BlockHitResult cubism$exposureRayAcrossSeam(Level level, ClipContext context, Operation<BlockHitResult> original) {
		SeamLayout layout = SeamLayout.of(level);
		return layout == null ? original.call(level, context) : SeamInteraction.clip(level, layout, context);
	}

	@WrapOperation(method = "explode", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
	private void cubism$pushInEntityRegion(Entity entity, Vec3 nextVelocity, Operation<Void> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		if (layout == null) {
			original.call(entity, nextVelocity);
			return;
		}
		Vec3 current = entity.getDeltaMovement();
		Vec3 knockback = nextVelocity.subtract(current);
		original.call(entity, current.add(this.cubism$turnInto(entity, knockback)));
	}

	@WrapOperation(method = "explode", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
	private Object cubism$playerKnockbackInPlayerRegion(Map<Object, Object> hitPlayers, Object player, Object knockback, Operation<Object> original) {
		return original.call(hitPlayers, player, this.cubism$turnInto((Entity) player, (Vec3) knockback));
	}

	@Unique
	private Vec3 cubism$turnInto(Entity entity, Vec3 direction) {
		SeamLayout layout = SeamLayout.of(this.level);
		return layout == null ? direction : SeamInteraction.turnIntoRegionOf(layout, direction, this.x, this.z, entity.getX(), entity.getZ());
	}
}
