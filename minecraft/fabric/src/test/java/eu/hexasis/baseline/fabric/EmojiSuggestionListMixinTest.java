package eu.hexasis.baseline.fabric;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiSuggestionListMixinTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-010")
	void rendersEmojiIconsAtTheEndOfFabricSuggestionListRendering() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.fabric.mixin.client.EmojiSuggestionListMixin", false, getClass().getClassLoader());
		var renderHook = mixin.getDeclaredMethod("baseline$renderEmojiSuggestions",
				GuiGraphicsExtractor.class, int.class, int.class, CallbackInfo.class);
		Inject injection = renderHook.getAnnotation(Inject.class);

		assertNotNull(injection);
		assertArrayEquals(new String[]{
				"extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"}, injection.method());
		assertEquals("TAIL", injection.at()[0].value());
	}

	@Test
	@Tag("TestID=VCS-UT-EMJ-012")
	void appliesEmojiSuggestionsWhenTheirIconIsClicked() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.fabric.mixin.client.EmojiSuggestionListMixin", false, getClass().getClassLoader());
		var clickHook = mixin.getDeclaredMethod("baseline$insertEmojiOnIconClick",
				int.class, int.class, CallbackInfoReturnable.class);
		Inject injection = clickHook.getAnnotation(Inject.class);

		assertNotNull(injection);
		assertArrayEquals(new String[]{"mouseClicked(II)Z"}, injection.method());
		assertEquals("HEAD", injection.at()[0].value());
		assertTrue(injection.cancellable());
	}
}