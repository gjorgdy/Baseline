package eu.hexasis.baseline.server.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameServerConfigTest {
	@TempDir
	Path tempDirectory;

	@Test
	@Tag("TestID=VCS-UT-GSC-001")
	void createsEmptyEventAndLanguageCategoriesByDefault() throws IOException {
		Path configFile = tempDirectory.resolve("empty.json5");

		GameServerConfig config = GameServerConfig.loadOrCreate(
				configFile, "test-server", "Test Server", "T", "#123456", "minecraft");
		JsonObject writtenConfiguration = JsonParser.parseString(Files.readString(configFile)).getAsJsonObject();

		assertTrue(config.events().isEmpty());
		assertTrue(config.category("language").isEmpty());
		assertTrue(config.thisServer().has("id"));
		assertTrue(config.whitelist().has("enabled"));
		assertTrue(writtenConfiguration.get("events").isJsonObject());
		assertTrue(writtenConfiguration.get("language").isJsonObject());
		assertFalse(writtenConfiguration.getAsJsonObject("events").entrySet().iterator().hasNext());
	}

	@Test
	@Tag("TestID=VCS-UT-GSC-002")
	void registersEventsLanguageAndCustomCategoriesWithoutOverwritingConfiguredValues() throws IOException {
		Path configFile = tempDirectory.resolve("registered.json5");
		Files.writeString(configFile, """
				{
				  "platform": { "id": "hytale" },
				  "central_server": { "url": "wss://relay.example/baseline", "access_token": "keep-me" },
				  "this_server": {
				    "id": "hytale-server", "display_name": "My Hytale Server",
				    "profile_picture_url": null, "label": "H", "color": "#121b25"
				  },
				  "whitelist": { "enabled": false, "server_id": null, "role_id": "whitelist" },
				  "events": { "join_color": "#abcdef" },
				  "language": { "welcome_message": "Configured welcome" },
				  "telemetry": { "enabled": false }
				}
				""");
		GameServerConfigDefaults defaults = new GameServerConfigDefaults()
				.registerEvent("join_color", "#123456")
				.registerEvent("leave_color", "#654321")
				.registerLanguageMessage("welcome_message", "Default welcome")
				.registerLanguageMessage("denied_message", "Default denied")
				.registerCategory("telemetry", Map.of("enabled", true, "sample_rate", 0.5))
				.registerCategory("empty_extension", Map.of());

		GameServerConfig config = GameServerConfig.loadOrDefault(
				configFile, "fallback-server", "Fallback Server", "F", "#654321", "minecraft", defaults);
		JsonObject writtenConfiguration = JsonParser.parseString(Files.readString(configFile)).getAsJsonObject();

		assertEquals("hytale", config.platformId());
		assertEquals("hytale-server", config.serverId());
		assertEquals("My Hytale Server", config.serverName());
		assertFalse(config.whitelistEnabled());
		assertEquals("#abcdef", config.events().requireString("join_color"));
		assertEquals("#654321", config.events().requireString("leave_color"));
		assertEquals("Configured welcome", config.language().message("welcome_message", "fallback"));
		assertEquals("Default denied", config.language().message("denied_message", "fallback"));
		assertFalse(config.category("telemetry").booleanValue("enabled", true));
		assertEquals(0.5, config.category("telemetry").value("sample_rate").getAsDouble());
		assertTrue(writtenConfiguration.get("telemetry").isJsonObject());
		assertTrue(config.category("empty_extension").isEmpty());
		assertTrue(config.categories().containsKey("empty_extension"));

		Path generatedConfigFile = tempDirectory.resolve("generated.json5");
		GameServerConfig.loadOrCreate(
				generatedConfigFile, "hytale-server", "Hytale Server", "H", "#121b25", "hytale", defaults);
		JsonObject generatedConfiguration = JsonParser.parseString(Files.readString(generatedConfigFile)).getAsJsonObject();
		assertEquals("#123456", generatedConfiguration.getAsJsonObject("events").get("join_color").getAsString());
		assertEquals("Default welcome",
				generatedConfiguration.getAsJsonObject("language").get("welcome_message").getAsString());
		assertTrue(generatedConfiguration.get("empty_extension").isJsonObject());
	}

	@Test
	@Tag("TestID=VCS-UT-GSC-003")
	void rejectsCustomCategoriesThatCollideWithBuiltInSections() {
		GameServerConfigDefaults defaults = new GameServerConfigDefaults();

		assertThrows(IllegalArgumentException.class,
				() -> defaults.registerCategory("events", Map.of("join_color", "#123456")));
	}
}