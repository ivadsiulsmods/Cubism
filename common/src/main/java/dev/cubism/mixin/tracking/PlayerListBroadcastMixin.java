package dev.cubism.mixin.tracking;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.cube.SeamLayout;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sounds, block events and level events reach the players in range. A player sees across a seam, so the range check
 * uses the player moved into the region of the event. The packet keeps the stored position, which the client moves
 * to where it shows.
 *
 * Sable overwrites broadcast to read the player position whole, so each form of the read is wrapped and this mixin
 * applies after Sable's.
 */
@Mixin(value = PlayerList.class, priority = 1100)
public abstract class PlayerListBroadcastMixin {
	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;getX()D"), require = 0)
	private double cubism$listenerX(ServerPlayer player, Operation<Double> original, @Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 2) double z) {
		return cubism$listener(player, x, z).x;
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;getY()D"), require = 0)
	private double cubism$listenerY(ServerPlayer player, Operation<Double> original, @Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 2) double z) {
		return cubism$listener(player, x, z).y;
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;getZ()D"), require = 0)
	private double cubism$listenerZ(ServerPlayer player, Operation<Double> original, @Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 2) double z) {
		return cubism$listener(player, x, z).z;
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;position()Lnet/minecraft/world/phys/Vec3;"), require = 0)
	private Vec3 cubism$listenerPosition(ServerPlayer player, Operation<Vec3> original, @Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 2) double z) {
		return cubism$listener(player, x, z);
	}

	@Unique
	private static Vec3 cubism$listener(ServerPlayer player, double x, double z) {
		SeamLayout layout = SeamLayout.of(player.level());
		return layout == null ? player.position() : SeamInteraction.intoRegionOf(layout, player.position(), x, z);
	}
}
