package dev.cubism.client.mixin.player;

import dev.cubism.client.TurnableAvatarState;
import dev.cubism.seam.SeamInteraction;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The glide pose reads the velocity of the last tick, and the cape trails the position of the player. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin implements TurnableAvatarState {
	@Shadow protected Vec3 deltaMovementOnPreviousTick;

	@Override
	public void cubism$turn(int[] motion, double halfHeight) {
		AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
		this.deltaMovementOnPreviousTick = SeamInteraction.rotate(motion, this.deltaMovementOnPreviousTick);
		Vec3 cloak = SeamInteraction.move(motion, new Vec3(self.xCloak, self.yCloak + halfHeight, self.zCloak));
		Vec3 cloakO = SeamInteraction.move(motion, new Vec3(self.xCloakO, self.yCloakO + halfHeight, self.zCloakO));
		self.xCloak = cloak.x;
		self.yCloak = cloak.y - halfHeight;
		self.zCloak = cloak.z;
		self.xCloakO = cloakO.x;
		self.yCloakO = cloakO.y - halfHeight;
		self.zCloakO = cloakO.z;
	}
}
