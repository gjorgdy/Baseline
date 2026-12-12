package eu.hexasis.baseline.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConfigTest {
	@TempDir
	Path tempDirectory;

	@Test
	@Tag("TestID=VCS-UT-CFG-001")
	void usesDefaultsWithoutCreatingMissingClientConfig() throws IOException {
		Path configFile = tempDirectory.resolve("config.json5");

		Config config = Config.loadOrDefault(
				configFile, "client-server", "Client Server", "C", "#123456");

		assertEquals(URI.create("ws://127.0.0.1:25579/baseline"), config.endpoint());
		assertEquals("client-server", config.serverId());
		assertNull(config.serverToken());
		assertTrue(config.whitelistEnabled());
		assertNull(config.whitelistServerId());
		assertEquals("whitelist", config.whitelistRoleId());
		assertEquals("You are not on this server's Baseline whitelist.",
				config.language().whitelistLoginDenied());
		assertFalse(Files.exists(configFile));
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-002")
	void loadsExistingConfigWithoutReplacingItWithDefaults() throws IOException {
		Path configFile = tempDirectory.resolve("config.json5");
		Config.loadOrCreate(configFile, "configured-server", "Configured Server", "S", "#654321");

		Config config = Config.loadOrDefault(
				configFile, "fallback-server", "Fallback Server", "F", "#123456");

		assertEquals("configured-server", config.serverId());
		assertTrue(Files.exists(configFile));
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-003")
	void loadsNestedJson5Configuration() throws IOException {
		Path configFile = tempDirectory.resolve("config.json5");
		Files.writeString(configFile, """
				{
				  // Relay endpoint and server token
				  "central_server": {
				    "url": "wss://relay.example.com/baseline",
				    "access_token": "server-access-token"
				  },
				  "this_server": {
				    "id": "configured-server",
				    "display_name": "Configured Server",
				    "label": "S",
				    "color": "#654321"
				  },
				  "events": {
				    "join_color": "#123456",
				    "leave_color": "#234567",
				    "death_color": "#345678",
				    "advancement_color": "#456789"
				  },
				  "whitelist": {
				    "enabled": true,
				    "server_id": null,
				    "role_id": "verified"
				  },
				  "language": {
				    "whitelist_login_denied": "Access denied.",
				    "whitelist_access_revoked": "Access removed.",
				    "message_send_failed": "Message error: {reason}"
				  }
				}
				""");

		Config config = Config.loadOrDefault(
				configFile, "fallback-server", "Fallback Server", "F", "#123456");

		assertEquals(URI.create("wss://relay.example.com/baseline"), config.endpoint());
		assertEquals("configured-server", config.serverId());
		assertEquals("Configured Server", config.serverName());
		assertEquals("#123456", config.joinEventColorHex());
		assertEquals("#234567", config.leaveEventColorHex());
		assertEquals("#345678", config.deathEventColorHex());
		assertEquals("#456789", config.advancementEventColorHex());
		assertEquals("server-access-token", config.serverToken());
		assertTrue(config.whitelistEnabled());
		assertEquals("Access denied.", config.language().whitelistLoginDenied());
		assertEquals("Access removed.", config.language().whitelistAccessRevoked());
		assertEquals("Message error: relay unavailable",
				config.language().messageSendFailed("relay unavailable"));
		assertEquals("Your image could not be shared: upload failed",
				config.language().imageShareFailed("upload failed"));
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-004")
	void createsNestedJson5ConfigurationWithServerFeatures() throws IOException {
		Path configFile = tempDirectory.resolve("baseline").resolve("config.json5");
		Config.loadOrCreate(configFile, "server", "Server", "S", "#123456");

		JsonObject config = JsonParser.parseString(Files.readString(configFile)).getAsJsonObject();

		assertTrue(config.has("central_server"));
		assertEquals("ws://127.0.0.1:25579/baseline",
				config.getAsJsonObject("central_server").get("url").getAsString());
		assertEquals("server", config.getAsJsonObject("this_server").get("id").getAsString());
		assertTrue(config.has("events"));
		assertTrue(config.has("language"));
		assertTrue(config.getAsJsonObject("whitelist").get("enabled").getAsBoolean());
		assertTrue(config.getAsJsonObject("whitelist").get("server_id").isJsonNull());
		assertEquals("whitelist", config.getAsJsonObject("whitelist").get("role_id").getAsString());
		assertEquals("Your Baseline whitelist access was revoked.",
				config.getAsJsonObject("language").get("whitelist_access_revoked").getAsString());
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-005")
	void migratesLegacyFlatConfigurationToTheNewLocationAndShape() throws IOException {
		Path configFile = tempDirectory.resolve("baseline").resolve("config.json5");
		Path legacyConfigFile = tempDirectory.resolve("baseline.json");
		Files.writeString(legacyConfigFile, """
				{
				  "url": "wss://relay.example.com/baseline",
				  "server_id": "legacy-server",
				  "server_name": "Legacy Server",
				  "channel_label": "L",
				  "channel_color": "#654321",
				  "server_token": "legacy-token",
				  "whitelist_enabled": false
				}
				""");

		Config config = Config.loadOrCreate(
				configFile, legacyConfigFile, "fallback", "Fallback", "F", "#123456");

		assertEquals(URI.create("wss://relay.example.com/baseline"), config.endpoint());
		assertEquals("legacy-server", config.serverId());
		assertEquals("legacy-token", config.serverToken());
		assertFalse(config.whitelistEnabled());
		assertTrue(Files.exists(configFile));
		assertFalse(Files.exists(legacyConfigFile));
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-006")
	void acceptsTheDocumentedConfigurationWithoutOptionalEventSettings() throws IOException {
		Path configFile = tempDirectory.resolve("config.json5");
		Files.writeString(configFile, """
				{
				  // To connect to the central server
				  "central_server": {
				    "url": "wss://relay.example.com/baseline",
				    "access_token": "access-token"
				  },
				  // Registration of this server (the Minecraft server)
				  "this_server": {
				    "id": "survival",
				    "display_name": "Survival",
				    "label": "S",
				    "color": "#63d0ff"
				  },
				  // Control who can join based on a role a user has
				  "whitelist": {
				    "enabled": true,
				    "server_id": null, // use this server's scope
				    "role_id": "whitelist"
				  }
				}
				""");

		Config config = Config.loadOrDefault(
				configFile, "fallback", "Fallback", "F", "#123456");

		assertEquals(URI.create("wss://relay.example.com/baseline"), config.endpoint());
		assertEquals("survival", config.serverId());
		assertEquals("S", config.channelLabel());
		assertEquals("#63d0ff", config.channelColorHex());
		assertEquals("access-token", config.serverToken());
		assertTrue(config.whitelistEnabled());
		assertNull(config.whitelistServerId());
		assertEquals("whitelist", config.whitelistRoleId());
		assertEquals("#55FF55", config.joinEventColorHex());
		assertEquals("You are not on this server's Baseline whitelist.",
				config.language().whitelistLoginDenied());
	}
}