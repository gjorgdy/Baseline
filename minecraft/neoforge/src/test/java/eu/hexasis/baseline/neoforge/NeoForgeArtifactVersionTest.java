package eu.hexasis.baseline.neoforge;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

	@Test
	@Tag("TestID=VCS-UT-NEO-002")
	void includesSharedClientLibrariesInTheNeoForgeClientRuntimeClasspath() throws IOException {
		String clientClasspathPath = System.getProperty("baseline.client.legacyClasspath");
		assertNotNull(clientClasspathPath);
		Path clientClasspath = Path.of(clientClasspathPath);
		List<String> artifactNames = Files.readAllLines(clientClasspath).stream()
				.map(Path::of)
				.map(path -> path.getFileName().toString())
				.toList();

		assertTrue(artifactNames.stream().anyMatch(name -> name.matches("jcodec-\\d.*\\.jar")));
		assertTrue(artifactNames.stream().anyMatch(name -> name.startsWith("jcodec-javase-")));
		assertTrue(artifactNames.stream().anyMatch(name -> name.startsWith("webp-imageio-")));
		assertTrue(artifactNames.stream().anyMatch(name -> name.startsWith("emoji-java-")));
		assertTrue(artifactNames.stream().anyMatch(name -> name.startsWith("json-")));
	}
}