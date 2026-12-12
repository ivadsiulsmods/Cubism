package dev.cubism.client.mixin.world;

import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractMinecart.class)
public interface MinecartLerpAccessor {
	@Accessor("lerpSteps")
	int cubism$lerpSteps();

	@Accessor("lerpSteps")
	void cubism$setLerpSteps(int steps);

	@Accessor("lerpX")
	double cubism$lerpX();

	@Accessor("lerpY")
	double cubism$lerpY();

	@Accessor("lerpZ")
	double cubism$lerpZ();
}
