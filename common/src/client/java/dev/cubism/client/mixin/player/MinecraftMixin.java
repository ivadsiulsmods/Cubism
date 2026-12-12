package dev.cubism.client.mixin.player;

import dev.cubism.client.debug.LoadTraceClient;
import dev.cubism.debug.LoadTrace;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "doWorldLoad", at = @At("HEAD"))
	private void cubism$traceWorldLoad(CallbackInfo ci) {
		LoadTraceClient.beginIfIdle("singleplayer world opened");
		LoadTrace.event("client: doWorldLoad, starting the integrated server");
	}

	@Inject(method = "doWorldLoad", at = @At("TAIL"))
	private void cubism$traceServerReady(CallbackInfo ci) {
		LoadTrace.event("client: integrated server ready, connecting");
	}

	@Inject(method = "runTick", at = @At("HEAD"))
	private void cubism$traceFrame(CallbackInfo ci) {
		LoadTraceClient.frame((Minecraft) (Object) this);
	}
}
