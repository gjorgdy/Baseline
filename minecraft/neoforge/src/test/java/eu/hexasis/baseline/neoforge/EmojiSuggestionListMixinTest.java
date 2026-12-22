package eu.hexasis.baseline.neoforge;

import net.minecraft.client.gui.GuiGraphics;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class EmojiSuggestionListMixinTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-011")
	void rendersEmojiIconsAtTheEndOfNeoForgeSuggestionListRendering() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.client.EmojiSuggestionListMixin", false, getClass().getClassLoader());
		var renderHook = mixin.getDeclaredMethod("baseline$renderEmojiSuggestions",
				GuiGraphics.class, int.class, int.class, CallbackInfo.class);
		Inject injection = renderHook.getAnnotation(Inject.class);

		assertNotNull(injection);
		assertArrayEquals(new String[]{"render(Lnet/minecraft/client/gui/GuiGraphics;II)V"}, injection.method());
		assertEquals("TAIL", injection.at()[0].value());
	}
}