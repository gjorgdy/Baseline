package eu.hexasis.baseline.hytale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HytalePluginManifestTest {
	@Test
	@Tag("TestID=VCS-UT-HYT-025")
	void usesTheSharedGradleVersion() throws IOException {
		String expectedVersion = System.getProperty("baseline.version");
		assertNotNull(expectedVersion);

		String pluginManifest;
		try (InputStream manifestStream = getClass().getResourceAsStream("/manifest.json")) {
			assertNotNull(manifestStream);
			pluginManifest = new String(manifestStream.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(pluginManifest.contains("\"Version\": \"" + expectedVersion + "\""));
	}
}