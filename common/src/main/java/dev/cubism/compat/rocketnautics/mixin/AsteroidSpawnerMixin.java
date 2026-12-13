package dev.cubism.compat.rocketnautics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.content.physics.AsteroidSpawner;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cosmonautics spawns asteroids around a player above Y 5000 in any dimension. In the space region of a cube that Y
 * is a storage height, and Sable removes sub-levels that far up, so asteroids spawn only in deep space.
 */
@Mixin(value = AsteroidSpawner.class, remap = false)
public abstract class AsteroidSpawnerMixin {
	@WrapOperation(method = "onPlayerTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;getY()D"))
	private static double cubism$groundOnCube(ServerPlayer player, Operation<Double> original) {
		return CosmonauticsPlanet.layout(player.level()) != null ? 0.0 : original.call(player);
	}
}
