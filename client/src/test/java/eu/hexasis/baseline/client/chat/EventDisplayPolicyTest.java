package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineEvent;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EventDisplayPolicyTest {
	@Test
	@Tag("TestID=VCS-UT-EVT-002")
	void keepsAllEventsForJoinRecapInsteadOfDisplayingThemLive() {
		BaselineEvent ownJoin = event("survival", "Player joined");
		BaselineEvent ownLeave = event("survival", "Player left");
		BaselineEvent ownDeath = event("survival", "Player died");
		BaselineEvent ownAdvancement = event("survival", "Advancement earned");
		BaselineEvent remoteJoin = event("creative", "Player joined");
		BaselineEvent remoteLeave = event("creative", "Player left");
		BaselineEvent remoteDeath = event("creative", "Player died");
		BaselineEvent remoteChallenge = event("creative", "Challenge completed");

		assertTrue(EventDisplayPolicy.isLocallyPublishedJoin(ownJoin, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownJoin, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownLeave, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownDeath, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownAdvancement, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(remoteJoin, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(remoteLeave, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(remoteDeath, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(remoteChallenge, "survival"));
	}

	private static BaselineEvent event(String sourceServerId, String title) {
		return new BaselineEvent(sourceServerId, sourceServerId, "baseline/general", 0xFFFFFF,
				title, null, null, "Player event", "Player");
	}
}