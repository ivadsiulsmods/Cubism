package dev.cubism.compat.rocketnautics.mixin;

import com.google.gson.JsonElement;
import dev.devce.rocketnautics.content.orbit.universe.UniverseLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;

@Mixin(value = UniverseLoader.class, remap = false)
public interface UniverseLoaderAccessor {
	@Invoker("apply")
	void cubism$apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler);
}
