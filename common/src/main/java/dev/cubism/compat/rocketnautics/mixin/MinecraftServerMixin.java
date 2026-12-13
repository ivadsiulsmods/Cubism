package dev.cubism.compat.rocketnautics.mixin;

import com.google.gson.JsonElement;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.content.orbit.universe.UniverseLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.InactiveProfiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Builds the Cosmonautics universe again once the overworld exists, when its cube size differs from the one the data
 * packs were loaded with. In single player the data packs load before the world type is chosen.
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Shadow
	public abstract ServerLevel overworld();

	@Inject(method = "createLevels", at = @At("TAIL"))
	private void cubism$sizeUniverse(CallbackInfo ci) {
		Map<ResourceLocation, JsonElement> files = CosmonauticsPlanet.rebuildFor(CosmonauticsPlanet.layout(this.overworld()));
		if (files != null) {
			((UniverseLoaderAccessor) (Object) UniverseLoader.INSTANCE).cubism$apply(files, ((MinecraftServer) (Object) this).getResourceManager(), InactiveProfiler.INSTANCE);
		}
	}
}
