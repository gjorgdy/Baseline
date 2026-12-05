package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChannelPolicyTest {
	@Test
	@Tag("TestID=VCS-UT-SP-001")
	void disablesBaselineOnlyForUnpublishedSingleplayerWorlds() {
		assertFalse(ChannelPolicy.isEnabled(true, false));
		assertTrue(ChannelPolicy.isEnabled(true, true));
		assertTrue(ChannelPolicy.isEnabled(false, false));
		assertTrue(ChannelPolicy.isEnabled(false, true));
	}
}