package eu.hexasis.baseline.neoforge;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerNameMixinConfigurationTest {
	@Test
	@Tag("TestID=VCS-UT-NAM-001")
	void loadsPlayerNameStylingMixinOnBothLogicalSides() throws ReflectiveOperationException, IOException {
		String configuration;
		try (var input = getClass().getResourceAsStream("/baseline.mixins.json")) {
			assertNotNull(input);
			configuration = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
		assertTrue(configuration.matches("(?s).*\\\"mixins\\\"\\s*:\\s*\\[[^]]*\\\"PlayerMixin\\\"[^]]*].*"));
		assertFalse(configuration.matches("(?s).*\\\"server\\\"\\s*:\\s*\\[[^]]*\\\"PlayerMixin\\\"[^]]*].*"));

		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.PlayerMixin", false, getClass().getClassLoader());
		var handler = mixin.getDeclaredMethod("baseline$applyNicknameToName", CallbackInfoReturnable.class);
		Inject injection = handler.getAnnotation(Inject.class);

		assertNotNull(injection);
		assertArrayEquals(new String[]{"getName"}, injection.method());
		assertTrue(injection.cancellable());
	}
}