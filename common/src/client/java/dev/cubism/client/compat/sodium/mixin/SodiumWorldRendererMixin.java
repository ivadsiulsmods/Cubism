package dev.cubism.client.compat.sodium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cubism.client.SeamClient;
import dev.cubism.client.render.SeamRenderer;
import dev.cubism.client.compat.sodium.SeamFaces;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.util.SortedSet;
import net.caffeinemc.mods.sodium.client.SodiumClientMod;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTracker;
import net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTrackerHolder;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.SortBehavior;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.services.PlatformRuntimeInformation;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.server.level.BlockDestructionProgress;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives Sodium a section manager per face region, routes chunks and rebuilds to the manager of their face, and draws
 * the faces next to the camera face folded over the seams. Only applies in a world with seams.
 */
@Mixin(value = SodiumWorldRenderer.class, remap = false)
public abstract class SodiumWorldRendererMixin {
	@Shadow @Final private Minecraft client;
	@Shadow private ClientLevel level;
	@Shadow private int renderDistance;
	@Shadow private Vector3d lastCameraPos;
	@Shadow private RenderSectionManager renderSectionManager;

	@Shadow public abstract void reload();

	@Inject(method = "initRenderer", at = @At("HEAD"), cancellable = true)
	private void cubism$initFaces(CommandList commandList, CallbackInfo ci) {
		SeamFaces.destroyAllBut(this.renderSectionManager);
		if (SeamClient.layout == null) {
			return;
		}
		if (this.renderSectionManager != null) {
			this.renderSectionManager.destroy();
		}
		SortBehavior sort = PlatformRuntimeInformation.getInstance().isDevelopmentEnvironment() && !SodiumClientMod.options().debug.terrainSortingEnabled
			? SortBehavior.OFF
			: SortBehavior.DYNAMIC_DEFER_NEARBY_ZERO_FRAMES;
		this.renderDistance = this.client.options.getEffectiveRenderDistance();
		int face = SeamFaces.faceOfCamera(this.client.gameRenderer.getMainCamera());
		SeamFaces.start(this.level, this.renderDistance, sort, face);
		this.renderSectionManager = SeamFaces.manager(face);
		ChunkTracker tracker = ChunkTrackerHolder.get(this.level);
		ChunkTracker.forEachChunk(tracker.getReadyChunks(), (x, z) -> SeamFaces.manager(SeamFaces.faceOfChunk(x)).onChunkAdded(x, z));
		ci.cancel();
	}

	@Inject(method = "unloadLevel", at = @At("HEAD"))
	private void cubism$deleteFaces(CallbackInfo ci) {
		SeamFaces.destroyAllBut(this.renderSectionManager);
	}

	@Inject(method = "processChunkEvents", at = @At("HEAD"), cancellable = true)
	private void cubism$routeChunkEvents(CallbackInfo ci) {
		if (!SeamFaces.active()) {
			return;
		}
		SeamFaces.forEachManager(RenderSectionManager::beforeSectionUpdates);
		ChunkTrackerHolder.get(this.level).forEachEvent(
			(x, z) -> SeamFaces.manager(SeamFaces.faceOfChunk(x)).onChunkAdded(x, z),
			(x, z) -> {
				RenderSectionManager manager = SeamFaces.existing(SeamFaces.faceOfChunk(x));
				if (manager != null) {
					manager.onChunkRemoved(x, z);
				}
			});
		ci.cancel();
	}

	@Inject(method = "setupTerrain", at = @At("HEAD"))
	private void cubism$swapPrimary(Camera camera, Viewport viewport, boolean spectator, boolean immediately, CallbackInfo ci) {
		if (SeamClient.layout == null) {
			return;
		}
		if (!SeamFaces.active()) {
			this.reload();
		}
		int face = SeamFaces.faceOfCamera(camera);
		if (face != SeamFaces.primary()) {
			SeamFaces.setPrimary(face);
			this.renderSectionManager = SeamFaces.manager(face);
			this.renderSectionManager.markGraphDirty();
			this.lastCameraPos = null;
		}
	}

	@Inject(method = "setupTerrain", at = @At("TAIL"))
	private void cubism$driveFaces(Camera camera, Viewport viewport, boolean spectator, boolean immediately, CallbackInfo ci) {
		if (SeamFaces.active()) {
			SeamFaces.drive(camera, viewport, spectator, immediately, immediately ? this.renderDistance : 1);
		}
	}

	/** The other faces draw their water before the camera face, which is nearest, so that its water does not hide theirs. */
	@Inject(method = "drawChunkLayer", at = @At("HEAD"))
	private void cubism$drawFacesWater(RenderType layer, ChunkRenderMatrices matrices, double x, double y, double z, CallbackInfo ci) {
		if (SeamFaces.active() && layer == RenderType.translucent()) {
			SeamFaces.draw(layer, matrices);
		}
	}

	@Inject(method = "drawChunkLayer", at = @At("TAIL"))
	private void cubism$drawFaces(RenderType layer, ChunkRenderMatrices matrices, double x, double y, double z, CallbackInfo ci) {
		if (SeamFaces.active() && layer == RenderType.solid()) {
			SeamFaces.draw(layer, matrices);
		}
	}

	@Inject(method = "scheduleTerrainUpdate", at = @At("TAIL"))
	private void cubism$dirtyFaces(CallbackInfo ci) {
		if (SeamFaces.active()) {
			SeamFaces.forEachManager(RenderSectionManager::markGraphDirty);
		}
	}

	/**
	 * Sodium replaces the block change of vanilla with its own, which comes here and not through setSectionDirty. The
	 * sections across the seam are marked here too, or a block broken at the diagonal left the blocks of the next face
	 * without the sides that it uncovered, and the terrain behind them showed through.
	 */
	@Inject(method = "scheduleRebuildForChunk", at = @At("HEAD"))
	private void cubism$rebuildAcrossSeam(int x, int y, int z, boolean playerChanged, CallbackInfo ci) {
		SeamRenderer.markAcrossSeamDirty(x, y, z, playerChanged);
	}

	/**
	 * Only the call is routed, so that the method still returns normally. Sable marks the sections of its sub-levels at
	 * the end of it, and a cancel there left every sub-level unbuilt and invisible.
	 */
	@WrapOperation(method = "scheduleRebuildForChunk", at = @At(value = "INVOKE",
		target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;scheduleRebuild(IIIZ)V"))
	private void cubism$routeRebuild(RenderSectionManager manager, int x, int y, int z, boolean playerChanged, Operation<Void> original) {
		original.call(SeamFaces.active() ? SeamFaces.manager(SeamFaces.faceOfChunk(x)) : manager, x, y, z, playerChanged);
	}

	@Inject(method = "isSectionReady", at = @At("HEAD"), cancellable = true)
	private void cubism$routeReady(int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
		if (SeamFaces.active()) {
			RenderSectionManager manager = SeamFaces.existing(SeamFaces.faceOfChunk(x));
			cir.setReturnValue(manager != null && manager.isSectionBuilt(x, y, z));
		}
	}

	@Inject(
		method = "renderBlockEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/RenderBuffers;Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;Lnet/minecraft/client/Camera;FLcom/llamalad7/mixinextras/sugar/ref/LocalBooleanRef;)V",
		at = @At("TAIL")
	)
	private void cubism$renderFaceBlockEntities(
		PoseStack poseStack, RenderBuffers buffers, Long2ObjectMap<SortedSet<BlockDestructionProgress>> progressions, Camera camera, float tickDelta,
		LocalBooleanRef glowing, CallbackInfo ci
	) {
		if (SeamFaces.active()) {
			SeamFaces.renderBlockEntities(camera, tickDelta, poseStack, buffers.bufferSource());
		}
	}
}
