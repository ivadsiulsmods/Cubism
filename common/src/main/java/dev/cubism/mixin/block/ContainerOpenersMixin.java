package dev.cubism.mixin.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every 5 ticks a chest counts the entities that have it open, in a box around its stored position. A player on
 * another face is stored in another region, so the count missed them: the lid stayed open and the count went wrong
 * for later opens. The search also looks across each seam.
 */
@Mixin(ContainerOpenersCounter.class)
public abstract class ContainerOpenersMixin {
	@WrapOperation(
		method = "getPlayersWithContainerOpen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;")
	)
	private List<Player> cubism$playersOnOtherFaces(Level level, EntityTypeTest<Player, Player> filter, AABB box, Predicate<? super Player> predicate, Operation<List<Player>> original) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return original.call(level, filter, box, predicate);
		}
		Vec3 center = box.getCenter();
		return SeamInteraction.acrossSeams(layout, center.x, center.z, box, shown -> original.call(level, filter, shown, predicate));
	}
}
