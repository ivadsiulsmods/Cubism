package dev.cubism.mixin.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.seam.SeamUpdates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.InstantNeighborUpdater;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(InstantNeighborUpdater.class)
public abstract class InstantNeighborUpdaterMixin {
	@WrapOperation(
		method = "neighborChanged(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;Lnet/minecraft/core/BlockPos;Z)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/redstone/NeighborUpdater;executeUpdate(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;Lnet/minecraft/core/BlockPos;Z)V")
	)
	private void cubism$updateAcrossSeam(
		Level level, BlockState state, BlockPos pos, Block changed, BlockPos neighborPos, boolean movedByPiston, Operation<Void> original
	) {
		SeamUpdates.neighborChanged(level, state, pos, changed, neighborPos, movedByPiston, original);
	}

	@WrapOperation(
		method = "shapeUpdate",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/redstone/NeighborUpdater;executeShapeUpdate(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;II)V")
	)
	private void cubism$shapeAcrossSeam(
		LevelAccessor level, Direction direction, BlockState neighborState, BlockPos pos, BlockPos neighborPos, int flags, int limit, Operation<Void> original
	) {
		SeamUpdates.shapeUpdate(level, direction, neighborState, pos, neighborPos, flags, limit, original);
	}
}
