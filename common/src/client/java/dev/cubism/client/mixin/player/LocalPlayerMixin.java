package dev.cubism.client.mixin.player;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.client.CubeFlight;
import dev.cubism.seam.ItemAim;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin extends LivingEntity implements ItemAim.Source {
	protected LocalPlayerMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	@Override
	public Vec3 cubism$itemEye() {
		return CubeFlight.eyePosition(this, 1.0F, this.getEyePosition());
	}

	/** Inside the air frame of {@link CubeFlight}, the move of vanilla still collides in the face frame. */
	@WrapMethod(method = "move")
	private void cubism$moveFromAirFrame(MoverType moverType, Vec3 delta, Operation<Void> original) {
		if (CubeFlight.inFrame()) {
			CubeFlight.moveInFaceFrame((LocalPlayer) (Object) this, delta, turned -> original.call(moverType, turned));
		} else {
			original.call(moverType, delta);
		}
	}

	// Creative flight goes up and down along the up of the air frame.
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 cubism$flyUpInAirFrame(Vec3 velocity, double x, double y, double z, Operation<Vec3> original) {
		Vec3 change = CubeFlight.upInFrame((LocalPlayer) (Object) this, new Vec3(x, y, z));
		return original.call(velocity, change.x, change.y, change.z);
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void cubism$tickFlight(CallbackInfo ci) {
		CubeFlight.tick((LocalPlayer) (Object) this);
		dev.cubism.client.debug.DebugTrace.fall((LocalPlayer) (Object) this);
	}

	@Override
	public void turn(double xo, double yo) {
		if (!CubeFlight.turn((LocalPlayer) (Object) this, xo, yo)) {
			super.turn(xo, yo);
		}
	}

	@Override
	public void moveRelative(float speed, Vec3 input) {
		LocalPlayer player = (LocalPlayer) (Object) this;
		Quaternionf space = CubeFlight.spaceMoveFrame(player);
		Vec3 push = space == null ? cubism$inputVector(input, speed, CubeFlight.moveYaw(player))
			: CubeFlight.fromFrame(space, cubism$inputVector(input, speed, CubeFlight.yawInFrame(player, space)));
		this.setDeltaMovement(this.getDeltaMovement().add(push));
	}

	@Unique
	private static Vec3 cubism$inputVector(Vec3 relative, float motionScaler, float facing) {
		double d0 = relative.lengthSqr();
		if (d0 < 1.0E-7) {
			return Vec3.ZERO;
		} else {
			Vec3 vec3 = (d0 > 1.0 ? relative.normalize() : relative).scale((double) motionScaler);
			float f = Mth.sin(facing * (float) (Math.PI / 180.0));
			float f1 = Mth.cos(facing * (float) (Math.PI / 180.0));
			return new Vec3(vec3.x * (double) f1 - vec3.z * (double) f, vec3.y, vec3.z * (double) f1 + vec3.x * (double) f);
		}
	}
}
