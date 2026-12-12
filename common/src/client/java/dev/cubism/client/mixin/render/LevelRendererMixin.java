package dev.cubism.client.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cubism.client.CubeFlight;
import dev.cubism.client.SeamClient;
import dev.cubism.client.debug.LoadTraceClient;
import dev.cubism.client.render.CubeSky;
import dev.cubism.client.render.SeamRenderer;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamContact;
import dev.cubism.seam.SeamInteraction;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the seam terrain, entities and block entities next to the vanilla ones, and marks seam sections dirty. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	@Shadow @Final private Minecraft minecraft;
	@Shadow private ClientLevel level;
	@Shadow @Final private EntityRenderDispatcher entityRenderDispatcher;
	@Shadow @Final private BlockEntityRenderDispatcher blockEntityRenderDispatcher;

	/**
	 * The frame of the cube that shader effects read, set before the sky. Vanilla makes no sky in a level without a
	 * sky, such as a Nether that the game started in, so the sky cannot set it there.
	 */
	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void cubism$setCubeFrame(
		DeltaTracker deltaTracker, boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer, LightTexture lightTexture, Matrix4f frustumMatrix,
		Matrix4f projectionMatrix, CallbackInfo ci
	) {
		if (this.level == null) {
			return;
		}
		float partialTicks = deltaTracker.getGameTimeDeltaPartialTick(false);
		SeamLayout layout = SeamLayout.of(this.level);
		Entity body = camera.getEntity();
		Vec3 focus = body == null ? camera.getPosition() : CubeFlight.timeFocus(body, partialTicks);
		CubeSky.setSurfaceUp(layout, focus);
		if (layout != null) {
			Vector3f viewUp = new Vector3f(0.0F, 1.0F, 0.0F);
			if (body != null) {
				CubeFlight.viewFrame(body, partialTicks).transform(viewUp);
			}
			CubeSky.setCubeFrame(layout, camera.getPosition(), viewUp);
		} else {
			CubeSky.setFlatScroll(camera.getPosition());
		}
	}

	@Inject(
		method = "renderLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;compileSections(Lnet/minecraft/client/Camera;)V")
	)
	private void cubism$hideOtherFaces(CallbackInfo ci, @Local(argsOnly = true) Camera camera) {
		if (!SeamClient.SODIUM) {
			SeamRenderer.hideOtherFacesFromVanilla((LevelRenderer) (Object) this, camera.getPosition());
		}
	}

	@Inject(
		method = "renderLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;compileSections(Lnet/minecraft/client/Camera;)V", shift = At.Shift.AFTER)
	)
	private void cubism$prepareSeams(CallbackInfo ci, @Local(argsOnly = true) Camera camera, @Local Frustum frustum) {
		SeamRenderer.prepareFrame((LevelRenderer) (Object) this, camera.getBlockPosition(), camera.getPosition(), frustum);
	}

	@WrapOperation(
		method = "renderLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V")
	)
	private void cubism$renderSeamLayer(
		LevelRenderer self, RenderType renderType, double x, double y, double z, Matrix4f frustumMatrix, Matrix4f projectionMatrix, Operation<Void> original
	) {
		// The other faces draw their water before the camera face, which is nearest, so that its water does not hide theirs.
		boolean translucent = renderType == RenderType.translucent();
		if (!translucent) {
			original.call(self, renderType, x, y, z, frustumMatrix, projectionMatrix);
		}
		SeamRenderer.renderLayer(
			self, renderType, frustumMatrix, projectionMatrix,
			(type, cameraX, cameraY, cameraZ, modelView, projection) -> original.call(self, type, cameraX, cameraY, cameraZ, modelView, projection)
		);
		if (translucent) {
			original.call(self, renderType, x, y, z, frustumMatrix, projectionMatrix);
		}
	}

	/** Mods draw at the stage of a terrain layer once a frame, after the vanilla draw, not again for each face. */
	@WrapOperation(
		method = "renderSectionLayer",
		at = @At(
			value = "INVOKE",
			target = "Lnet/neoforged/neoforge/client/ClientHooks;dispatchRenderStage(Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/LevelRenderer;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;ILnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;)V"
		)
	)
	private void cubism$stageOnce(
		RenderType renderType, LevelRenderer levelRenderer, Matrix4f modelView, Matrix4f projection, int renderTick, Camera camera, Frustum frustum,
		Operation<Void> original
	) {
		if (!SeamRenderer.drawingSeams()) {
			original.call(renderType, levelRenderer, modelView, projection, renderTick, camera, frustum);
		}
	}

	@ModifyExpressionValue(
		method = "compileSections",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;isDirty()Z")
	)
	private boolean cubism$keepSeamMesh(boolean dirty, @Local SectionRenderDispatcher.RenderSection section) {
		if (dirty && SeamRenderer.keepsSeamMesh(section)) {
			section.setNotDirty();
			return false;
		}
		return dirty;
	}

	@Inject(method = "allChanged", at = @At("HEAD"))
	private void cubism$resetSeams(CallbackInfo ci) {
		SeamRenderer.reset();
	}

	/**
	 * True while a block change marks sections dirty. Seam sections rebuild those first, because a light update can
	 * wait but a changed block shows at once. A piston block that moves onto the next face is a block entity there,
	 * and it showed only after the rebuild, when its move was over.
	 */
	@Unique private boolean cubism$blockChanging;

	@Inject(method = {"blockChanged", "setBlocksDirty"}, at = @At("HEAD"))
	private void cubism$startBlockChange(CallbackInfo ci) {
		this.cubism$blockChanging = true;
	}

	@Inject(method = {"blockChanged", "setBlocksDirty"}, at = @At("RETURN"))
	private void cubism$endBlockChange(CallbackInfo ci) {
		this.cubism$blockChanging = false;
	}

	/** Block and light changes in seam sections reach this method too, but vanilla only knows its own view area. */
	@Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
	private void cubism$markSeamDirty(int sectionX, int sectionY, int sectionZ, boolean playerChanged, CallbackInfo ci) {
		boolean urgent = playerChanged || this.cubism$blockChanging;
		LoadTraceClient.count("dirty.sections");
		SeamRenderer.markDirty(sectionX, sectionY, sectionZ, urgent);
		if (!SeamClient.SODIUM) {
			SeamRenderer.markAcrossSeamDirty(sectionX, sectionY, sectionZ, urgent);
		}
	}

	@WrapOperation(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"
		)
	)
	private boolean cubism$skipOtherRegion(
		EntityRenderDispatcher dispatcher, Entity entity, Frustum frustum, double camX, double camY, double camZ, Operation<Boolean> original
	) {
		if (SeamRenderer.inOtherRegion(entity, camX, camZ) || SeamRenderer.torn(entity)) {
			return false;
		}
		return original.call(dispatcher, entity, frustum, camX, camY, camZ);
	}

	/**
	 * Vanilla hides an entity until the section it stands in is compiled. After a crossing, the section of the player
	 * waits for a compile in the new region, and the player would vanish for those frames. The seam renderer still
	 * holds a mesh for the other sections of the new face then.
	 */
	@WrapOperation(
		method = "renderLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z")
	)
	private boolean cubism$showPlayerWhileCompiling(LevelRenderer renderer, BlockPos pos, Operation<Boolean> original, @Local Entity entity) {
		return original.call(renderer, pos)
			|| SeamClient.layout != null && (entity == this.minecraft.player || SeamRenderer.hasSeamMesh(pos));
	}

	@WrapOperation(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"
		)
	)
	private void cubism$entityOwnLight(
		LevelRenderer self, Entity entity, double camX, double camY, double camZ, float partialTicks, PoseStack poseStack, MultiBufferSource buffers,
		Operation<Void> original
	) {
		poseStack.pushPose();
		SeamRenderer.keepOwnLight(poseStack, entity.getX(), entity.getY() + entity.getBbHeight() / 2.0, entity.getZ());
		original.call(self, entity, camX, camY, camZ, partialTicks, poseStack, buffers);
		poseStack.popPose();
	}

	@Inject(
		method = "renderLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endLastBatch()V", ordinal = 0)
	)
	private void cubism$renderSeamEntities(
		CallbackInfo ci, @Local(argsOnly = true) DeltaTracker deltaTracker, @Local(argsOnly = true) Camera camera, @Local PoseStack poseStack,
		@Local MultiBufferSource.BufferSource buffers
	) {
		SeamRenderer.renderOtherRegionEntities(
			this.level, (LevelRenderer) (Object) this, this.entityRenderDispatcher, camera.getPosition(), deltaTracker, poseStack, buffers
		);
	}

	@WrapOperation(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"
		)
	)
	private void cubism$blockEntityOwnLight(
		BlockEntityRenderDispatcher dispatcher, BlockEntity blockEntity, float partialTicks, PoseStack poseStack, MultiBufferSource buffers,
		Operation<Void> original
	) {
		BlockPos pos = blockEntity.getBlockPos();
		SeamRenderer.keepOwnLight(poseStack, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
		original.call(dispatcher, blockEntity, partialTicks, poseStack, buffers);
	}

	@Inject(
		method = "renderLevel",
		at = @At(value = "CONSTANT", args = "stringValue=destroyProgress")
	)
	private void cubism$renderSeamBlockEntities(
		CallbackInfo ci, @Local(argsOnly = true) DeltaTracker deltaTracker, @Local(argsOnly = true) Camera camera, @Local PoseStack poseStack,
		@Local MultiBufferSource.BufferSource buffers
	) {
		SeamRenderer.renderBlockEntities(this.blockEntityRenderDispatcher, camera.getPosition(), deltaTracker.getGameTimeDeltaPartialTick(false), poseStack, buffers);
		SeamRenderer.renderCracks((LevelRenderer) (Object) this, camera.getPosition(), poseStack);
	}

	/**
	 * A spectator with the eye in a solid block draws without occlusion culling, and sees the caves through the rock.
	 * Past the diagonal, the storage of the camera face is air and the rock there is the rock of the next face, so
	 * culling came back on within a block or two of an edge and the far caves disappeared.
	 */
	@WrapOperation(
		method = "setupRender",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")
	)
	private BlockState cubism$eyeBlockAcrossSeam(ClientLevel level, BlockPos pos, Operation<BlockState> original) {
		return SeamContact.touched(level, pos, original.call(level, pos));
	}

	/** A targeted block across a seam is stored in another face region. Its outline goes where the block shows. */
	@WrapOperation(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;renderHitOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/entity/Entity;DDDLnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"
		)
	)
	private void cubism$outlineAcrossSeam(
		LevelRenderer self, PoseStack poseStack, VertexConsumer consumer, Entity entity, double camX, double camY, double camZ, BlockPos pos, BlockState state,
		Operation<Void> original
	) {
		SeamLayout layout = SeamClient.layout;
		int cameraFace = layout == null ? -1 : SeamInteraction.regionFace(layout, camX, camZ);
		int blockFace = layout == null ? -1 : SeamInteraction.regionFace(layout, pos.getX(), pos.getZ());
		if (cameraFace < 0 || blockFace < 0 || cameraFace == blockFace) {
			original.call(self, poseStack, consumer, entity, camX, camY, camZ, pos, state);
			return;
		}
		poseStack.pushPose();
		SeamRenderer.applyMotion(poseStack, layout.motion(blockFace, cameraFace), new Vec3(camX, camY, camZ), false);
		original.call(self, poseStack, consumer, entity, 0.0, 0.0, 0.0, pos, state);
		poseStack.popPose();
	}
}
