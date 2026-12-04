package eu.hexasis.baseline.central;

import eu.hexasis.baseline.discord.DiscordConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class DiscordConfigurationTest {
	@Test
	void statusCategoryIdIsPreservedAndValidated() {
		DiscordConfiguration configuration = new DiscordConfiguration(
				true, "token", "123456789012345678", Set.of("123456789012345678"),
				null, "234567890123456789");

		configuration.validate();
		assertEquals("234567890123456789", configuration.withEnabled(false).statusCategoryId());
	}

	@Test
	void statusCategoryIdMustBeNumericWhenConfigured() {
		DiscordConfiguration configuration = new DiscordConfiguration(
				true, "token", "123456789012345678", Set.of("123456789012345678"), null, "not-a-category");

		assertThrows(IllegalArgumentException.class, configuration::validate);
	}
}
