package dev.cubism.client.compat.rocketnautics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cosmonautics turns the solar system with the camera for every dimension except the overworld, which it treats as
 * flat. On a cube the overworld takes the same turn, so the solar system lines up with the face under the camera and
 * with space.
 */
@Mixin(value = DeepSpaceHandler.class, remap = false)
public abstract class DeepSpaceHandlerMixin {
	@WrapOperation(
		method = "renderUniverseForLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;dimension()Lnet/minecraft/resources/ResourceKey;",
			ordinal = 1
		)
	)
	private static ResourceKey<Level> cubism$turnOnCube(Level level, Operation<ResourceKey<Level>> original) {
		return CosmonauticsPlanet.layout(level) != null ? null : original.call(level);
	}
}
