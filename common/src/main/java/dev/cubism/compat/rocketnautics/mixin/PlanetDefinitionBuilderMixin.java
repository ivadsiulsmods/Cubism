package dev.cubism.compat.rocketnautics.mixin;

import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.orbit.universe.builder.PlanetDefinitionBuilder;
import dev.devce.rocketnautics.content.orbit.universe.builder.UniverseDefinitionBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives the overworld planet and its moons the size of the cube before Cosmonautics builds them. */
@Mixin(value = PlanetDefinitionBuilder.class, remap = false)
public abstract class PlanetDefinitionBuilderMixin {
	@Inject(method = "build", at = @At("HEAD"))
	private void cubism$scale(UniverseDefinitionBuilder universe, CallbackInfoReturnable<CubePlanet> cir) {
		CosmonauticsPlanet.scale((PlanetDefinitionBuilder) (Object) this, universe);
	}
}
