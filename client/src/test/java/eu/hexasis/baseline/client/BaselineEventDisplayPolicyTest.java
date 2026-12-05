package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineEvent;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineEventDisplayPolicyTest {
	@Test
	@Tag("TestID=VCS-UT-EVT-002")
	void leavesNativeLifecycleMessagesLocalAndRetainsDeathsForRecapOnly() {
		BaselineEvent ownJoin = event("survival", "Player joined");
		BaselineEvent ownLeave = event("survival", "Player left");
		BaselineEvent ownDeath = event("survival", "Player died");
		BaselineEvent remoteJoin = event("creative", "Player joined");
		BaselineEvent remoteLeave = event("creative", "Player left");
		BaselineEvent remoteDeath = event("creative", "Player died");

		assertTrue(BaselineEventDisplayPolicy.isLocallyPublishedJoin(ownJoin, "survival"));
		assertFalse(BaselineEventDisplayPolicy.shouldDisplayLive(ownJoin, "survival"));
		assertFalse(BaselineEventDisplayPolicy.shouldDisplayLive(ownLeave, "survival"));
		assertFalse(BaselineEventDisplayPolicy.shouldDisplayLive(ownDeath, "survival"));
		assertTrue(BaselineEventDisplayPolicy.shouldDisplayLive(remoteJoin, "survival"));
		assertTrue(BaselineEventDisplayPolicy.shouldDisplayLive(remoteLeave, "survival"));
		assertFalse(BaselineEventDisplayPolicy.shouldDisplayLive(remoteDeath, "survival"));
	}

	private static BaselineEvent event(String sourceServerId, String title) {
		return new BaselineEvent(sourceServerId, sourceServerId, "baseline/global", 0xFFFFFF,
				title, null, null, "Player event", "Player");
	}
}