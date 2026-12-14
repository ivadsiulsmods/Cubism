package dev.cubism.compat.lithostitched.mixin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@Mixin(RegistryDataLoader.class)
public abstract class RegistryDataLoaderMixin {
	// The generator and the preview both look up cubism:seam. Keep its column bounds and let the active
	// Overworld pack supply the noise cells, router and surface rules before Lithostitched applies its modifiers.
	@ModifyExpressionValue(
		method = "loadContentsFromManager",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/resources/FileToIdConverter;listMatchingResources(Lnet/minecraft/server/packs/resources/ResourceManager;)Ljava/util/Map;")
	)
	private static Map<ResourceLocation, Resource> cubism$terrain(
		Map<ResourceLocation, Resource> resources, @Local(argsOnly = true) ResourceManager manager
	) {
		ResourceLocation seam = ResourceLocation.fromNamespaceAndPath("cubism", "worldgen/noise_settings/seam.json");
		Resource cube = resources.get(seam);
		boolean lithosphere = manager.getNamespaces().contains("lithosphere");
		boolean terralith = manager.getNamespaces().contains("terralith");
		if (cube == null || !lithosphere && !terralith) {
			return resources;
		}
		ResourceLocation path = ResourceLocation.withDefaultNamespace("worldgen/noise_settings/overworld.json");
		Resource overworld = resources.get(path);
		Map<ResourceLocation, Resource> result = new LinkedHashMap<>(resources);
		result.put(seam, new Resource(cube.source(), () -> {
			try (var packReader = overworld.openAsReader(); var cubeReader = cube.openAsReader()) {
				JsonObject settings = JsonParser.parseReader(packReader).getAsJsonObject();
				// Both packs replace the same file. Keep Lithosphere's mountains and Terralith's biome surfaces
				// regardless of which one has priority.
				if (lithosphere && terralith) {
					for (Resource layer : manager.getResourceStack(path)) {
						try (var reader = layer.openAsReader()) {
							JsonObject pack = JsonParser.parseReader(reader).getAsJsonObject();
							JsonObject router = pack.getAsJsonObject("noise_router");
							if (new JsonPrimitive("lithosphere:density/final_density").equals(router.get("final_density"))) {
								settings.add("noise_router", router);
								settings.add("noise", pack.get("noise"));
							} else if (new JsonPrimitive("minecraft:overworld/noise_router/final_density").equals(router.get("final_density"))) {
								settings.add("surface_rule", pack.get("surface_rule"));
							}
						}
					}
				}
				JsonObject column = JsonParser.parseReader(cubeReader).getAsJsonObject().getAsJsonObject("noise");
				JsonObject noise = settings.getAsJsonObject("noise");
				noise.add("min_y", column.get("min_y"));
				noise.add("height", column.get("height"));
				return new ByteArrayInputStream(settings.toString().getBytes(StandardCharsets.UTF_8));
			}
		}));
		return result;
	}
}
