package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineEvent;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EventDisplayPolicyTest {
	@Test
	@Tag("TestID=VCS-UT-EVT-002")
	void displaysAdvancementEventsLiveWhileKeepingOtherEventsForJoinRecap() {
		BaselineEvent ownJoin = event("survival", "Player joined");
		BaselineEvent ownLeave = event("survival", "Player left");
		BaselineEvent ownDeath = event("survival", "Player died");
		BaselineEvent ownAdvancement = event("survival", "Advancement earned");
		BaselineEvent remoteJoin = event("creative", "Player joined");
		BaselineEvent remoteLeave = event("creative", "Player left");
		BaselineEvent remoteDeath = event("creative", "Player died");
		BaselineEvent remoteAdvancement = event("creative", "Advancement earned");
		BaselineEvent remoteGoal = event("creative", "Goal reached");
		BaselineEvent remoteChallenge = event("creative", "Challenge completed");

		assertTrue(EventDisplayPolicy.isLocallyPublishedJoin(ownJoin, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownJoin, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownLeave, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownDeath, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(ownAdvancement, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(remoteJoin, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(remoteLeave, "survival"));
		assertFalse(EventDisplayPolicy.shouldDisplayLive(remoteDeath, "survival"));
		assertTrue(EventDisplayPolicy.shouldDisplayLive(remoteAdvancement, "survival"));
		assertTrue(EventDisplayPolicy.shouldDisplayLive(remoteGoal, "survival"));
		assertTrue(EventDisplayPolicy.shouldDisplayLive(remoteChallenge, "survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-EVT-005")
	void darkensOnlyMessagesWithAColoredPipePrefix() {
		assertTrue(EventDisplayPolicy.hasColoredPipePrefix("| Alex joined the game", true));
		assertFalse(EventDisplayPolicy.hasColoredPipePrefix("| Alex joined the game", false));
		assertFalse(EventDisplayPolicy.hasColoredPipePrefix("Alex joined the game", true));
		assertEquals(0x50000000, EventDisplayPolicy.slightlyDarkenBackground(0x40000000));
		assertEquals(0xFF737373, EventDisplayPolicy.slightlyDarkenBackground(0xFF808080));
		assertEquals(0x00000000, EventDisplayPolicy.slightlyDarkenBackground(0x00000000));
		assertEquals(0xFFE5E5E5, EventDisplayPolicy.slightlyDarkenBackground(0xFFFFFFFF));
	}

	private static BaselineEvent event(String sourceServerId, String title) {
		return new BaselineEvent(sourceServerId, sourceServerId, "baseline/general", 0xFFFFFF,
				title, null, null, "Player event", "Player");
	}
}