package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DiscordConfigurationTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID:VCS-UT-DIS-001")
	void loadsEnvironmentValuesAndAppliesEnvironmentOverrides() throws IOException {
		Path envFile = temporaryDirectory.resolve(".env");
		Files.writeString(envFile, """
				# Bot settings
				DISCORD_ENABLED=true
				DISCORD_TOKEN=file-token
				DISCORD_GUILD_ID=123456789012345678
				DISCORD_ADMIN_USER_IDS=123456789012345678, 234567890123456789
				DISCORD_LOG_CHANNEL_ID=
				""");

		DiscordConfiguration configuration = DiscordConfiguration.load(
				envFile, Map.of("DISCORD_TOKEN", "environment-token"));

		assertTrue(configuration.enabled());
		assertEquals("environment-token", configuration.token());
		assertEquals("123456789012345678", configuration.guildId());
		assertEquals(Set.of("123456789012345678", "234567890123456789"), configuration.adminUserIds());
		assertNull(configuration.logChannelId());
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-002")
	void loadsQuotedValuesAndIgnoresComments() throws IOException {
		Path envFile = temporaryDirectory.resolve("quoted.env");
		Files.writeString(envFile, "DISCORD_TOKEN='quoted-token'\n# ignored\n");

		DiscordConfiguration configuration = DiscordConfiguration.load(envFile, Map.of());

		assertEquals("quoted-token", configuration.token());
		assertFalse(configuration.enabled());
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-003")
	void rejectsMalformedEnvironmentEntries() throws IOException {
		Path envFile = temporaryDirectory.resolve("invalid.env");
		Files.writeString(envFile, "DISCORD_ENABLED\n");

		assertThrows(IllegalArgumentException.class,
				() -> DiscordConfiguration.load(envFile, Map.of()));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-004")
	void disabledConfigurationDoesNotRequireCredentials() {
		new DiscordConfiguration(false, null, null, Set.of(), null, null).validate();
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-005")
	void enabledConfigurationRequiresValidSnowflakeIds() {
		DiscordConfiguration configuration = new DiscordConfiguration(
				true, "token", "invalid-guild", Set.of("123456789012345678"), null, null);

		assertThrows(IllegalArgumentException.class, configuration::validate);
	}
}