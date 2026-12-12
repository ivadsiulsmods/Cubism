package dev.cubism.client.mixin.sky;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.cubism.client.CubeFlight;
import dev.cubism.cube.SeamLayout;
import dev.cubism.time.CubeTime;
import dev.cubism.time.CubeTimeLevel;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * The frame reads the time of day at the local time of the camera: the lightmap, the sky and fog colors, the stars and
 * the sun of vanilla. It is read at the body center, the same point the sky of the cube reads, or the shading of the
 * world and the sky would follow two local times near an edge.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererTimeMixin {
	@Shadow @Final Minecraft minecraft;

	@WrapMethod(method = "renderLevel")
	private void cubism$atLocalTime(DeltaTracker deltaTracker, Operation<Void> original) {
		ClientLevel level = this.minecraft.level;
		Entity body = this.minecraft.getCameraEntity();
		CubeTime.State time = level == null ? null : ((CubeTimeLevel) level).cubism$cubeTime();
		SeamLayout layout = time == null ? null : SeamLayout.of(level);
		if (layout == null || body == null) {
			original.call(deltaTracker);
			return;
		}
		Vec3 focus = layout.ownerStorage(CubeFlight.timeFocus(body, deltaTracker.getGameTimeDeltaPartialTick(false)));
		long clock = CubeTime.clockTicks(level);
		time.sampleAt(clock + CubeTime.offsetTicks(layout, clock, focus.x, focus.y, focus.z), () -> {
			original.call(deltaTracker);
			return null;
		});
	}
}
