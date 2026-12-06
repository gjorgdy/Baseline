package eu.hexasis.baseline.central;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatScopeConfigurationTest {
	@Test
	@Tag("TestID=VCS-UT-SCP-001")
	void usesConfiguredGeneralNameForNetworkAndLocalChannels() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("baseline", "lobby", Map.of());

		assertEquals("baseline/lobby", scopes.globalChannel());
		assertEquals("survival/lobby", scopes.serverChannel("survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-SCP-002")
	void defaultsUnassignedServersToPrivateScopes() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("baseline", "general", Map.of());

		assertTrue(scopes.canPublish("survival", "survival/general"));
		assertTrue(scopes.canReceive("survival", "survival/general"));
		assertFalse(scopes.canReceive("creative", "survival/general"));
		assertTrue(scopes.canReceive("creative", "baseline/general"));
	}

	@Test
	@Tag("TestID=VCS-UT-SCP-003")
	void sharesLocalChannelsOnlyWithServersAssignedToTheSameScope() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration(
				"baseline", "general", Map.of("survival", "vanilla", "creative", "vanilla"));

		assertEquals("vanilla/general", scopes.serverChannel("survival"));
		assertTrue(scopes.canPublish("survival", "vanilla/general"));
		assertTrue(scopes.canReceive("creative", "vanilla/general"));
		assertFalse(scopes.canPublish("aeronautics", "vanilla/general"));
		assertFalse(scopes.canReceive("aeronautics", "vanilla/general"));
		assertTrue(scopes.isKnownChannel("vanilla/general"));
		assertFalse(scopes.isKnownChannel("aeronautics/general"));
	}

	@Test
	@Tag("TestID=VCS-UT-SCP-004")
	void rejectsInvalidNamesAndServerAssignments() {
		assertThrows(IllegalArgumentException.class,
				() -> new ChatScopeConfiguration("Baseline", "general", Map.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new ChatScopeConfiguration("baseline", "general/chat", Map.of()));
		assertThrows(IllegalArgumentException.class,
				() -> new ChatScopeConfiguration("baseline", "general", Map.of("invalid/id", "vanilla")));
		assertThrows(IllegalArgumentException.class,
				() -> new ChatScopeConfiguration("baseline", "general", Map.of("survival", "Vanilla")));
		assertThrows(IllegalArgumentException.class,
				() -> new ChatScopeConfiguration("baseline", "general", Map.of("survival", "baseline")));
	}
}