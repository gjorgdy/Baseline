package eu.hexasis.baseline.neoforge;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiClickMixinTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-007")
	void blocksEmojiClicksThroughTheChatMouseHandlerWithoutInvalidTargets() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.client.ChatScreenMixin", false, getClass().getClassLoader());
		var mouseClickHandler = mixin.getDeclaredMethod("baseline$openMediaViewer",
				double.class, double.class, int.class, CallbackInfoReturnable.class);
		Inject mouseClickInjection = mouseClickHandler.getAnnotation(Inject.class);

		assertNotNull(mouseClickInjection);
		assertArrayEquals(new String[]{"mouseClicked(DDI)Z"}, mouseClickInjection.method());
		assertTrue(mouseClickInjection.cancellable());
		assertFalse(Arrays.stream(mixin.getDeclaredMethods())
				.map(method -> method.getAnnotation(Inject.class))
				.filter(injection -> injection != null)
				.flatMap(injection -> Arrays.stream(injection.method()))
				.anyMatch(target -> target.contains("handleComponentClicked")));
	}
}