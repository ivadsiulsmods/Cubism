package dev.cubism.neoforge.client;

import dev.cubism.client.CubismClient;
import dev.cubism.network.CubeNetworking;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The client handlers of the payloads. The common registration reaches this class only when a payload arrives on a client. */
public final class ClientPayloads {
	public static void protocol(CubeNetworking.ProtocolPayload payload, IPayloadContext context) {
		Component reason = CubismClient.protocolMismatch(payload);
		if (reason != null) {
			context.disconnect(reason);
		}
	}

	public static void seam(CubeNetworking.SeamPayload payload) {
		CubismClient.onSeam(payload);
	}

	public static void planet(CubeNetworking.PlanetPayload payload) {
		CubismClient.onPlanet(payload);
	}

	public static void movingBlock(CubeNetworking.MovingBlockPayload payload) {
		CubismClient.onMovingBlock(payload);
	}

	private ClientPayloads() {
	}
}
