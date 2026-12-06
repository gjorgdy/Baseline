package eu.hexasis.baseline.client.config;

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

final class ClientConfigTest {
	@TempDir
	Path tempDirectory;

	@Test
	@Tag("TestID=VCS-UT-CFG-001")
	void usesDefaultsWithoutCreatingMissingClientConfig() throws IOException {
		Path configFile = tempDirectory.resolve("baseline.json");

		ClientConfig config = ClientConfig.loadOrDefault(
				configFile, "client-server", "Client Server", "C", "#123456");

		assertEquals(URI.create("ws://127.0.0.1:25579/baseline"), config.endpoint());
		assertEquals("client-server", config.serverId());
		assertNull(config.serverToken());
		assertFalse(config.whitelistEnabled());
		assertFalse(Files.exists(configFile));
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-002")
	void loadsExistingConfigWithoutReplacingItWithDefaults() throws IOException {
		Path configFile = tempDirectory.resolve("baseline.json");
		ClientConfig.loadOrCreate(configFile, "configured-server", "Configured Server", "S", "#654321");

		ClientConfig config = ClientConfig.loadOrDefault(
				configFile, "fallback-server", "Fallback Server", "F", "#123456");

		assertEquals("configured-server", config.serverId());
		assertTrue(Files.exists(configFile));
	}
}