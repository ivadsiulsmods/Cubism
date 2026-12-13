package dev.cubism.client.compat.rocketnautics.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.cubism.compat.rocketnautics.CosmonauticsPlanet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Cosmonautics darkens the sky color above Y 800 for the altitude over a flat planet. In the space region of a cube
 * that Y is a storage height, and the cube sky reads the sky color there for the light of the air and the planet, so
 * the color is read at the top of the world instead.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
	@WrapMethod(method = "getSkyColor")
	private Vec3 cubism$skyUnderAltitude(Vec3 pos, float partialTick, Operation<Vec3> original) {
		ClientLevel level = (ClientLevel) (Object) this;
		double top = level.getMaxBuildHeight();
		if (pos.y > top && CosmonauticsPlanet.layout(level) != null) {
			pos = new Vec3(pos.x, top, pos.z);
		}
		return original.call(pos, partialTick);
	}
}
