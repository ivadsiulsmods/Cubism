package dev.cubism.client.mixin.sky;

import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.cubism.client.CubeFlight;
import dev.cubism.client.render.CubeSky;
import dev.cubism.cube.SeamLayout;
import dev.cubism.time.CubeTime;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.material.FogType;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Places the sun, moon and stars where the one sun of the cube stands in the sky of the camera face. Vanilla turns them
 * about one fixed axis; on the cube the axis is tilted and differs per face. Sky colors come from the local time.
 */
@Mixin(LevelRenderer.class)
public abstract class SkyRendererMixin {
	@Shadow private @Nullable ClientLevel level;
	@Shadow private @Nullable VertexBuffer starBuffer;
	@Shadow private int ticks;

	@Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
	private void cubism$renderCubeSky(
		Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci
	) {
		ClientLevel level = this.level;
		CubeSky.setCelestial(null);
		SeamLayout layout = level == null ? null : SeamLayout.of(level);
		if (layout == null || level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL) {
			return;
		}
		double ticks = CubeTime.clockTicks(level) + (level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) ? partialTick : 0.0F);
		Matrix3f celestial = CubeTime.celestial(layout, layout.regionOfX(Mth.floor(camera.getPosition().x)), ticks);
		CubeSky.setCelestial(celestial);
		Entity body = camera.getEntity();
		CubeSky.extract(level, camera.getPosition(), body == null ? camera.getPosition() : CubeFlight.timeFocus(body, partialTick), ticks);
		if (!CubeSky.drawsSky()) {
			return;
		}
		ci.cancel();
		// Mods that draw the sky of this dimension themselves keep it.
		if (level.effects().renderSky(level, this.ticks, partialTick, frustumMatrix, camera, projectionMatrix, isFoggy, skyFogSetup)) {
			return;
		}
		skyFogSetup.run();
		FogType fog = camera.getFluidInCamera();
		boolean blinded = camera.getEntity() instanceof LivingEntity living && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
		if (isFoggy || fog == FogType.POWDER_SNOW || fog == FogType.LAVA || blinded) {
			return;
		}
		CubeSky.renderSky(frustumMatrix, projectionMatrix, level, partialTick, this.starBuffer, skyFogSetup);
	}
}
