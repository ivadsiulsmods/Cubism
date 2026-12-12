package dev.cubism.mixin.tracking;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.cubism.debug.LoadTrace;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.seam.SeamTrackingView;
import dev.cubism.cube.SeamLayout;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sends a player the neighbor-face chunks that it can see across seams, together with the vanilla square. */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
	private static final int SEAM_HOLD_CHUNKS = 4;
	private static final int SEAM_NEAR_CHUNKS = 8;

	@Shadow @Final ServerLevel level;

	@Shadow
	protected abstract int getPlayerViewDistance(ServerPlayer player);

	@Shadow
	protected abstract void applyChunkTrackingView(ServerPlayer player, ChunkTrackingView next);

	@Shadow
	protected abstract void markChunkPendingToSend(ServerPlayer player, ChunkPos pos);

	@Shadow
	private static void dropChunk(ServerPlayer player, ChunkPos pos) {
		throw new AssertionError();
	}

	@Inject(method = "scheduleChunkLoad", at = @At("HEAD"))
	private void cubism$countLoad(CallbackInfoReturnable<?> cir) {
		LoadTrace.LOADS.incrementAndGet();
	}

	@Inject(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/storage/ChunkSerializer;write(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;)Lnet/minecraft/nbt/CompoundTag;"))
	private void cubism$countSave(CallbackInfoReturnable<Boolean> cir) {
		LoadTrace.SAVES.incrementAndGet();
	}

	@Inject(method = "updateChunkTracking", at = @At("HEAD"), cancellable = true)
	private void cubism$seamTracking(ServerPlayer player, CallbackInfo ci) {
		SeamLayout layout = SeamLayout.forTracking(this.level);
		if (layout == null) {
			return;
		}
		ci.cancel();
		int viewDistance = this.getPlayerViewDistance(player);
		// Vanilla counts the distance from the chunk of the player, which reaches about one chunk further than the
		// distance from the player itself. Without the extra chunk, the far ring of a face showed only while the player
		// stood on that face.
		int seamDistance = viewDistance + 1;
		LongOpenHashSet seamChunks = new LongOpenHashSet();
		layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), seamDistance, seamChunks);
		if (player.getChunkTrackingView() instanceof SeamTrackingView previous) {
			// A chunk that just left the distance stays for a few chunks of walking, so that moving along an edge does
			// not drop and send the chunks at the border of the distance again and again. The square of the face that
			// the player just left stays too, so that a crossing does not drop it and send it again as seam chunks.
			LongOpenHashSet loose = new LongOpenHashSet();
			layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), seamDistance + SEAM_HOLD_CHUNKS, loose);
			previous.forEach(pos -> {
				if (loose.contains(pos.toLong())) {
					seamChunks.add(pos.toLong());
				}
			});
		}
		LongOpenHashSet nearSeamChunks = new LongOpenHashSet();
		layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), Math.min(viewDistance, SEAM_NEAR_CHUNKS), nearSeamChunks);
		LongOpenHashSet simulatedSeamChunks = new LongOpenHashSet();
		int simulationDistance = Math.min(viewDistance, this.level.getServer().getPlayerList().getSimulationDistance());
		layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), simulationDistance, simulatedSeamChunks);
		int region = layout.regionAt(player.getBlockX(), player.getBlockZ());
		int regionX = layout.offsetX(region < 0 ? layout.faceIndexAt(player.getBlockX()) : region);
		int half = region == SeamLayout.SPACE ? SeamLayout.SPACE_HALF : layout.spacing / 2;
		SeamTrackingView next = new SeamTrackingView(
			new ChunkTrackingView.Positioned(player.chunkPosition(), viewDistance),
			SectionPos.blockToSectionCoord(regionX - half), SectionPos.blockToSectionCoord(regionX + half),
			SectionPos.blockToSectionCoord(-half), SectionPos.blockToSectionCoord(half),
			seamChunks, nearSeamChunks, simulatedSeamChunks
		);
		if (!next.equals(player.getChunkTrackingView())) {
			next.addTickets(this.level, player);
			this.applyChunkTrackingView(player, next);
		}
	}

	/** Vanilla diffs only two square views. For any other pair it drops every chunk and sends every chunk again. */
	@Inject(method = "applyChunkTrackingView", at = @At("HEAD"), cancellable = true)
	private void cubism$applySeamView(ServerPlayer player, ChunkTrackingView next, CallbackInfo ci) {
		ChunkTrackingView previous = player.getChunkTrackingView();
		if (!(next instanceof SeamTrackingView) && !(previous instanceof SeamTrackingView)) {
			return;
		}
		ci.cancel();
		if (player.level() != this.level) {
			return;
		}
		if (next instanceof SeamTrackingView to && !(previous instanceof SeamTrackingView from && from.base().center().equals(to.base().center()))) {
			player.connection.send(new ClientboundSetChunkCacheCenterPacket(to.base().center().x, to.base().center().z));
		}
		SeamTrackingView.difference(previous, next, pos -> this.markChunkPendingToSend(player, pos), pos -> dropChunk(player, pos));
		player.setChunkTrackingView(next);
	}

	// A player near a seam counts as close to the spawn chunks across it, at the distance the seam shows.
	@WrapOperation(method = "playerIsCloseEnoughForSpawning", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;euclideanDistanceSquared(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/entity/Entity;)D"))
	private double cubism$playerDistanceInChunkRegion(ChunkPos pos, Entity entity, Operation<Double> original) {
		SeamLayout layout = SeamLayout.of(this.level);
		if (layout == null) {
			return original.call(pos, entity);
		}
		Vec3 shown = SeamInteraction.intoRegionOf(layout, entity.position(), pos.getMiddleBlockX(), pos.getMiddleBlockZ());
		double dx = SectionPos.sectionToBlockCoord(pos.x, 8) - shown.x;
		double dz = SectionPos.sectionToBlockCoord(pos.z, 8) - shown.z;
		return dx * dx + dz * dz;
	}

	// The ticket count of vanilla only knows players in the same storage area. Returning true goes to the exact distance check.
	@ModifyExpressionValue(
		method = {"anyPlayerCloseEnoughForSpawning", "getPlayersCloseForSpawning"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap$DistanceManager;hasPlayersNearby(J)Z")
	)
	private boolean cubism$exactCheckAcrossSeams(boolean nearby) {
		return nearby || SeamLayout.of(this.level) != null;
	}
}
