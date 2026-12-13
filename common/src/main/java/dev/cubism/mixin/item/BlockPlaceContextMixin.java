package dev.cubism.mixin.item;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.sable.SableSeams;
import dev.cubism.platform.Platform;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.cube.SeamLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Next to a seam, the side of a block can face the cleared air outside the wedge. A block placed there goes to the
 * owner position, where the seam rendering shows it. The look of the player then turns into the frame of that face.
 * From space, a block goes to the face that stores its position. Where no face stores it, past the strip of a face,
 * nothing draws it, so it cannot be placed: building in space is not part of the mod yet.
 */
@Mixin(BlockPlaceContext.class)
public abstract class BlockPlaceContextMixin {
	@Unique private static final boolean CUBISM$SABLE = Platform.INSTANCE.isModLoaded("sable");

	@ModifyExpressionValue(
		method = "<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/phys/BlockHitResult;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;relative(Lnet/minecraft/core/Direction;)Lnet/minecraft/core/BlockPos;")
	)
	private BlockPos cubism$placeAcrossSeam(BlockPos pos, @Local(argsOnly = true) Level level) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return pos;
		}
		int[] owner = new int[3];
		return layout.spaceOwnerStorage(pos.getX(), pos.getY(), pos.getZ(), owner) ? new BlockPos(owner[0], owner[1], owner[2]) : SeamInteraction.owner(layout, pos);
	}

	@ModifyReturnValue(method = "canPlace", at = @At("RETURN"))
	private boolean cubism$placeOnlyOnFaces(boolean canPlace) {
		BlockPlaceContext self = (BlockPlaceContext) (Object) this;
		SeamLayout layout = SeamLayout.of(self.getLevel());
		BlockPos pos = self.getClickedPos();
		// Sable keeps the blocks of its ships in plots far outside every region, and draws them there itself.
		return canPlace && (layout == null || layout.inRegion(pos.getX(), pos.getZ())
			|| CUBISM$SABLE && SableSeams.inSubLevelPlot(self.getLevel(), pos));
	}

	// The vanilla order comes from the look of the player. Each direction turns into the frame of the clicked position.
	@ModifyExpressionValue(
		method = {"getNearestLookingDirection", "getNearestLookingDirections"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Direction;orderedByNearest(Lnet/minecraft/world/entity/Entity;)[Lnet/minecraft/core/Direction;")
	)
	private Direction[] cubism$lookOrderAcrossSeam(Direction[] directions) {
		int[] m = this.cubism$playerMotion();
		if (m != null) {
			for (int i = 0; i < directions.length; i++) {
				directions[i] = SeamInteraction.rotate(m, directions[i]);
			}
		}
		return directions;
	}

	@ModifyReturnValue(method = "getNearestLookingVerticalDirection", at = @At("RETURN"))
	private Direction cubism$verticalLookAcrossSeam(Direction direction) {
		int[] m = this.cubism$playerMotion();
		if (m == null) {
			return direction;
		}
		Vec3 view = SeamInteraction.rotate(m, ((BlockPlaceContext) (Object) this).getPlayer().getViewVector(1.0F));
		return view.y > 0.0 ? Direction.UP : Direction.DOWN;
	}

	private int @Nullable [] cubism$playerMotion() {
		BlockPlaceContext self = (BlockPlaceContext) (Object) this;
		SeamLayout layout = SeamLayout.of(self.getLevel());
		Player player = self.getPlayer();
		BlockPos pos = self.getClickedPos();
		return layout == null || player == null ? null : SeamInteraction.regionMotion(layout, player.getX(), player.getZ(), pos.getX() + 0.5, pos.getZ() + 0.5);
	}
}
