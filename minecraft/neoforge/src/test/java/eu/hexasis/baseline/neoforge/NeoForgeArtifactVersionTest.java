package eu.hexasis.baseline.neoforge;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class NeoForgeArtifactVersionTest {
	@Test
	@Tag("TestID=VCS-UT-NEO-001")
	void publishesTheSharedGradleVersionInItsJarManifest() throws IOException {
		String expectedVersion = System.getProperty("baseline.version");
		String artifactPath = System.getProperty("baseline.jar");
		assertNotNull(expectedVersion);
		assertNotNull(artifactPath);

		try (JarFile artifact = new JarFile(Path.of(artifactPath).toFile())) {
			assertEquals(expectedVersion, artifact.getManifest().getMainAttributes()
					.getValue(Attributes.Name.IMPLEMENTATION_VERSION));
		}
	}
}