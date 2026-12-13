package dev.cubism.compat.rocketnautics.mixin;

import com.google.gson.JsonElement;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.content.orbit.universe.UniverseLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Keeps the planet files of each universe build, to build it again when the cube size is known. */
@Mixin(value = UniverseLoader.class, remap = false)
public abstract class UniverseLoaderMixin {
	@Inject(
		method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
		at = @At("HEAD")
	)
	private void cubism$keepFiles(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler, CallbackInfo ci) {
		CosmonauticsPlanet.beginUniverse(files);
	}
}
