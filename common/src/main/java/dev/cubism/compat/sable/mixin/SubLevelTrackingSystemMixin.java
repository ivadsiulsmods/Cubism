package dev.cubism.compat.sable.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.sable.SableSeams;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Measures sub-level tracking range across cube seams and space so nearby airships stay synced across faces. */
@Mixin(value = SubLevelTrackingSystem.class, remap = false)
public abstract class SubLevelTrackingSystemMixin {
	@Shadow
	private ServerLevel level;

	@ModifyVariable(method = "shouldLoad", at = @At("HEAD"), argsOnly = true)
	private Vector3dc cubism$trackAcrossSeams(Vector3dc pos, @Local(argsOnly = true) Player player) {
		return SableSeams.inPlayerRegion(this.level, player, pos);
	}
}
