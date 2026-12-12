package dev.cubism.client.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.SortedSet;

@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
	@Invoker("setSectionDirty")
	void cubism$setSectionDirty(int sectionX, int sectionY, int sectionZ, boolean playerChanged);

	@Invoker("renderEntity")
	void cubism$renderEntity(Entity entity, double camX, double camY, double camZ, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource);

	@Accessor("viewArea")
	ViewArea cubism$viewArea();

	@Accessor("visibleSections")
	ObjectArrayList<SectionRenderDispatcher.RenderSection> cubism$visibleSections();

	@Accessor("renderBuffers")
	RenderBuffers cubism$renderBuffers();

	@Accessor("destructionProgress")
	Long2ObjectMap<SortedSet<BlockDestructionProgress>> cubism$destructionProgress();

	@Accessor("xTransparentOld")
	double cubism$xTransparentOld();

	@Accessor("xTransparentOld")
	void cubism$setXTransparentOld(double x);

	@Accessor("yTransparentOld")
	double cubism$yTransparentOld();

	@Accessor("yTransparentOld")
	void cubism$setYTransparentOld(double y);

	@Accessor("zTransparentOld")
	double cubism$zTransparentOld();

	@Accessor("zTransparentOld")
	void cubism$setZTransparentOld(double z);
}
