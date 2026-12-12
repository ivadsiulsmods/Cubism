package dev.cubism.client.mixin.render;

import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;

@Mixin(SectionRenderDispatcher.RenderSection.class)
public interface RenderSectionAccessor {
	@Accessor("buffers")
	Map<RenderType, VertexBuffer> cubism$buffers();

	@Mutable
	@Accessor("buffers")
	void cubism$setBuffers(Map<RenderType, VertexBuffer> buffers);

	@Invoker("cancelTasks")
	boolean cubism$cancelTasks();
}
