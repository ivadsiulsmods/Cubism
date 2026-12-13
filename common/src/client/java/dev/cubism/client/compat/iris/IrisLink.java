package dev.cubism.client.compat.iris;

import net.irisshaders.iris.shadows.ShadowRenderingState;

/** Calls into Iris. Only load this class when Iris is present. */
public final class IrisLink {
	private IrisLink() {}

	/**
	 * True inside the shadow pass. Iris keeps the render lists of every Sodium manager apart for this pass, so the managers
	 * of the other faces have shadow lists of their own too.
	 */
	public static boolean shadowsActive() {
		return ShadowRenderingState.areShadowsCurrentlyBeingRendered();
	}
}
