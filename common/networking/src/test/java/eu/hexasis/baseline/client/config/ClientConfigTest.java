package eu.hexasis.baseline.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientConfigTest {
	@TempDir
	Path tempDirectory;

	@Test
	@Tag("TestID=VCS-UT-CCF-001")
	void createsOnlySharedCategoriesAsObjects() throws IOException {
		Path configFile = tempDirectory.resolve("client.json5");

		ClientConfig config = ClientConfig.loadOrCreate(configFile, "minecraft");
		JsonObject writtenConfiguration = JsonParser.parseString(Files.readString(configFile)).getAsJsonObject();

		assertEquals(Set.of("platform", "central_server"), config.categories().keySet());
		assertTrue(writtenConfiguration.get("platform").isJsonObject());
		assertTrue(writtenConfiguration.get("central_server").isJsonObject());
		assertEquals("minecraft", config.platform().requireString("id"));
		assertEquals("ws://127.0.0.1:25579/baseline", config.centralServer().requireString("url"));
		assertTrue(config.category("events").isEmpty());
	}

	@Test
	@Tag("TestID=VCS-UT-CCF-002")
	void preservesExistingValuesAndNormalizesLegacyPlatformValue() throws IOException {
		Path configFile = tempDirectory.resolve("legacy.json5");
		String originalConfiguration = """
				{
				  "platform": "hytale",
				  "central_server": {
				    "url": "wss://relay.example/baseline",
				    "access_token": "keep-me"
				  },
				  "custom_category": { "enabled": true }
				}
				""";
		Files.writeString(configFile, originalConfiguration);

		ClientConfig config = ClientConfig.loadOrDefault(configFile, "minecraft");

		assertEquals("hytale", config.platformId());
		assertEquals("wss://relay.example/baseline", config.endpoint().toString());
		assertEquals("keep-me", config.serverToken());
		assertTrue(config.category("custom_category").booleanValue("enabled", false));
		assertFalse(config.categories().containsKey("events"));
		assertEquals(originalConfiguration, Files.readString(configFile));
	}

	@Test
	@Tag("TestID=VCS-UT-CCF-003")
	void loadsCommentedJson5Configuration() throws IOException {
		Path configFile = tempDirectory.resolve("commented.json5");
		Files.writeString(configFile, """
				{
				  // Shared configuration categories remain objects in JSON5 files.
				  "platform": { "id": "minecraft" },
				  "central_server": { "url": "ws://relay.example/baseline", "access_token": null }
				}
				""");

		ClientConfig config = ClientConfig.loadOrDefault(configFile, "minecraft");

		assertEquals("minecraft", config.platformId());
		assertEquals("ws://relay.example/baseline", config.endpoint().toString());
	}
}