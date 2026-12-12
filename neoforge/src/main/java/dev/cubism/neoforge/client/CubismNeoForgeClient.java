package dev.cubism.neoforge.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.cubism.CubismMod;
import dev.cubism.client.CubismClient;
import dev.cubism.client.render.CubeSky;
import dev.cubism.client.render.PlanetView;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The client events. NeoForge has no event at the start of a connection or after a change of the client level, where
 * Fabric has them, so {@code ClientPacketListenerMixin} and {@code MinecraftMixin} call those two.
 */
@Mod(value = CubismMod.MOD_ID, dist = Dist.CLIENT)
public final class CubismNeoForgeClient {
	public CubismNeoForgeClient(IEventBus modBus) {
		CubismClient.init();
		modBus.addListener(CubismNeoForgeClient::registerShaders);
		NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
			CubismClient.registerCommands(event.getDispatcher(), (source, line) -> source.sendSuccess(() -> line, false)));
		NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> CubismClient.onDisconnect());
		if (!FMLLoader.isProduction()) {
			NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> CubismClient.takeRequestedScreenshot(Minecraft.getInstance()));
		}
	}

	private static void registerShaders(RegisterShadersEvent event) {
		try {
			event.registerShader(
				new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(CubismMod.MOD_ID, "air"), DefaultVertexFormat.POSITION),
				CubeSky::setAirShader
			);
			event.registerShader(
				new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(CubismMod.MOD_ID, "planet"), DefaultVertexFormat.POSITION_COLOR),
				PlanetView::setShader
			);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
