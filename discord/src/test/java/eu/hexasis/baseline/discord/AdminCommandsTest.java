package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AdminCommandsTest {
	@Test
	@Tag("TestID=VCS-UT-DCC-001")
	void serverCommandNamesNormalizeDisplayNamesAndAvoidCollisions() {
		Map<String, String> commandNames = AdminCommands.serverCommandNames(Map.of(
				"network", "Baseline",
				"survival", "Survival Server",
				"survival-2", "Survival Server"));

		assertEquals(Map.of(
				"baseline-2", "network",
				"survival-server", "survival",
				"survival-server-2", "survival-2"), commandNames);
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-002")
	void serverChannelUsesItsConfiguredScopeAndGlobalGeneralName() {
		Map<String, String> serverScopes = Map.of("survival", "vanilla");

		assertEquals("vanilla/all", AdminCommands.localChannel("survival", serverScopes, "community/all"));
		assertEquals("creative/all", AdminCommands.localChannel("creative", serverScopes, "community/all"));
	}
}