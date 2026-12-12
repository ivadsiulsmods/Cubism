package dev.cubism.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;

import java.util.function.Consumer;

/** An icon over the cube preview that switches one of its views on and off. A switched off icon is gray. */
final class IconToggle extends AbstractWidget {
	private static final int SIZE = 20;
	private ResourceLocation icon;
	private final Consumer<Boolean> onChange;
	private boolean on;

	IconToggle(ResourceLocation icon, String key, boolean on, Consumer<Boolean> onChange) {
		super(0, 0, SIZE, SIZE, Component.translatable(key));
		this.icon = icon;
		this.on = on;
		this.onChange = onChange;
		this.setTooltip(Tooltip.create(Component.translatable(key)));
	}

	void setIcon(ResourceLocation icon) {
		this.icon = icon;
	}

	boolean on() {
		return this.on;
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		this.on = !this.on;
		this.onChange.accept(this.on);
	}

	@Override
	protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float a) {
		int x = this.getX();
		int y = this.getY();
		int tint = this.on ? 0xFFFFFFFF : this.isHovered() ? 0xFFB0B0B0 : 0xFF707070;
		graphics.setColor(
			FastColor.ARGB32.red(tint) / 255.0F, FastColor.ARGB32.green(tint) / 255.0F, FastColor.ARGB32.blue(tint) / 255.0F, FastColor.ARGB32.alpha(tint) / 255.0F
		);
		graphics.blit(this.icon, x + 2, y + 2, 0.0F, 0.0F, 16, 16, 16, 16);
		graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
