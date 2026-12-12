package dev.cubism.client.mixin.sky;

import dev.cubism.client.SeamClient;
import dev.cubism.client.render.CubeWeather;
import dev.cubism.cube.SeamLayout;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rain and snow over the neighbor faces near the camera, leaning toward the rounded surface. See {@link CubeWeather}. */
@Mixin(LevelRenderer.class)
public abstract class WeatherEffectRendererMixin {
	@Shadow private ClientLevel level;
	@Shadow private int ticks;

	@Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
	private void cubism$renderSnowAndRain(LightTexture lightTexture, float partialTick, double camX, double camY, double camZ, CallbackInfo ci) {
		SeamLayout layout = SeamClient.layout;
		if (layout == null) {
			return;
		}
		ci.cancel();
		if (this.level.effects().renderSnowAndRain(this.level, this.ticks, partialTick, lightTexture, camX, camY, camZ)) {
			return;
		}
		CubeWeather.renderSnowAndRain(this.level, layout, this.ticks, lightTexture, partialTick, new Vec3(camX, camY, camZ));
	}
}
