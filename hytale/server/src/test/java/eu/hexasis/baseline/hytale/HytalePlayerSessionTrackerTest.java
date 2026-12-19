package eu.hexasis.baseline.hytale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HytalePlayerSessionTrackerTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Test
	@Tag("TestID=VCS-UT-HYT-016")
	void acceptsOnlyOneDisconnectPerConnectedSession() {
		HytalePlayerSessionTracker tracker = new HytalePlayerSessionTracker();
		tracker.markConnected(PLAYER_ID);

		assertTrue(tracker.markDisconnected(PLAYER_ID));
		assertFalse(tracker.markDisconnected(PLAYER_ID));

		tracker.markConnected(PLAYER_ID);
		assertTrue(tracker.markDisconnected(PLAYER_ID));
	}
}