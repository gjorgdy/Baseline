package eu.hexasis.baseline.fabric.mixin.client;

import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Invokes the target screen's widget-registration method for Baseline UI components. */
@Mixin(Screen.class)
public interface ScreenMixin {
	/**
	 * Registers a renderable widget with the target screen.
	 *
	 * @param widget widget to add to the screen
	 * @param <T> widget type satisfying the target screen's listener, rendering, and narration contracts
	 * @return the same widget after the target screen has registered it
	 */
	@Invoker(value = "addRenderableWidget", remap = false)
	<T extends GuiEventListener & Renderable & NarratableEntry> T baseline$addRenderableWidget(T widget);
}