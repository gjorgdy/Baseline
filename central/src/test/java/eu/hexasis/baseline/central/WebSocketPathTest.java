package eu.hexasis.baseline.central;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WebSocketPathTest {
	@Test
	@Tag("TestID=VCS-UT-WSP-001")
	void normalizesCustomAndRootPaths() {
		assertEquals("/relay/v2", WebSocketPath.normalize("relay/v2"));
		assertEquals("/", WebSocketPath.normalize("/"));
		assertEquals("/", WebSocketPath.normalize(" "));
	}

	@Test
	@Tag("TestID=VCS-UT-WSP-002")
	void rejectsInvalidPathsAndMatchesConfiguredResourcePath() {
		assertThrows(IllegalArgumentException.class, () -> WebSocketPath.normalize("/relay?token=x"));
		assertThrows(IllegalArgumentException.class, () -> WebSocketPath.normalize("/../admin"));
		assertTrue(WebSocketPath.matches("/relay", "/relay?client=one"));
		assertTrue(WebSocketPath.matches("/", "/"));
		assertFalse(WebSocketPath.matches("/", "/baseline"));
		assertFalse(WebSocketPath.matches("/relay", "/relay/"));
	}
}