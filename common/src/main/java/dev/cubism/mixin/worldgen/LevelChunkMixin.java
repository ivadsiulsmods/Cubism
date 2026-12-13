package dev.cubism.mixin.worldgen;

import dev.cubism.cube.SeamLayout;
import it.unimi.dsi.fastutil.shorts.ShortList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin extends ChunkAccess {
	protected LevelChunkMixin(
		ChunkPos chunkPos,
		UpgradeData upgradeData,
		LevelHeightAccessor levelHeightAccessor,
		Registry<Biome> biomeRegistry,
		long inhabitedTime,
		@Nullable LevelChunkSection[] sections,
		@Nullable BlendingData blendingData
	) {
		super(chunkPos, upgradeData, levelHeightAccessor, biomeRegistry, inhabitedTime, sections, blendingData);
	}

	/**
	 * Generation queues fluid ticks and block rewrites for the cells that the aquifer touched. A queued cell outside the
	 * wedge was cleared to air, and rewriting it would cross a seam onto the face next to it, so only the cells inside
	 * the wedge are kept. The same goes for block entities that are saved outside the wedge.
	 */
	@Inject(method = "postProcessGeneration", at = @At("HEAD"))
	private void cubism$keepWedgeQueue(CallbackInfo ci) {
		LevelChunk chunk = (LevelChunk) (Object) this;
		SeamLayout layout = SeamLayout.of(chunk.getLevel());
		if (layout == null) {
			return;
		}
		ShortList[] queued = chunk.getPostProcessing();
		for (int i = 0; i < queued.length; i++) {
			if (queued[i] == null) {
				continue;
			}
			int sectionY = chunk.getSectionYFromSectionIndex(i);
			queued[i].removeIf((short packed) -> {
				BlockPos pos = ProtoChunk.unpackOffsetCoordinates(packed, sectionY, chunk.getPos());
				return layout.inRegion(pos.getX(), pos.getZ()) && !layout.insideWedge(pos.getX(), pos.getY(), pos.getZ());
			});
		}
		this.pendingBlockEntities.keySet().removeIf(pos -> layout.inRegion(pos.getX(), pos.getZ()) && !layout.insideWedge(pos.getX(), pos.getY(), pos.getZ()));
	}
}
