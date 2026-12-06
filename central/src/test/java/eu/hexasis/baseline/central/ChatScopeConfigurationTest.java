package eu.hexasis.baseline.central;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatScopeConfigurationTest {
	@Test
	@Tag("TestID=VCS-UT-SCP-001")
	void usesConfiguredGeneralNameForNetworkAndLocalChannels() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("baseline", "lobby");

		assertEquals("baseline/lobby", scopes.globalChannel());
		assertEquals("survival/lobby", scopes.serverChannel("survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-SCP-002")
	void serverIdsArePrivateLocalScopesAndNetworkChatIsShared() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("baseline", "general");

		assertEquals("survival/general", scopes.serverChannel("survival"));
		assertTrue(scopes.canPublish("survival", "survival/general"));
		assertTrue(scopes.canReceive("survival", "survival/general"));
		assertFalse(scopes.canReceive("creative", "survival/general"));
		assertTrue(scopes.canReceive("creative", "baseline/general"));
	}

	@Test
	@Tag("TestID=VCS-UT-SCP-003")
	void eachServerIdProducesASeparateLocalChannel() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("baseline", "general");

		assertEquals("survival/general", scopes.serverChannel("survival"));
		assertEquals("creative/general", scopes.serverChannel("creative"));
		assertNotEquals(scopes.serverChannel("survival"), scopes.serverChannel("creative"));
		assertTrue(scopes.isNetworkChannel("baseline/general"));
		assertFalse(scopes.isNetworkChannel("survival/general"));
	}

	@Test
	@Tag("TestID=VCS-UT-SCP-004")
	void rejectsInvalidScopeAndChannelNames() {
		assertThrows(IllegalArgumentException.class,
				() -> new ChatScopeConfiguration("Baseline", "general"));
		assertThrows(IllegalArgumentException.class,
				() -> new ChatScopeConfiguration("baseline", "general/chat"));
	}
}