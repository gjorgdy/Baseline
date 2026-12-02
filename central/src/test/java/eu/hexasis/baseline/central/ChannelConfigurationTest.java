package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChannelConfigurationTest {
	@Test
	void customChannelNamesAreValidatedAndApplied() {
		BaselineServer.validateChannelNames("community", "all");

		assertEquals("community/survival", BaselineProtocol.channelForServer("community", "survival"));
		assertTrue(BaselineProtocol.isGlobalChannel("community/all", "community", "all"));
		assertFalse(BaselineProtocol.isGlobalChannel("baseline/global", "community", "all"));
		assertEquals(BaselineProtocol.GLOBAL_COLOR_HEX,
				BaselineProtocol.channelColorHex("community/all", "community", "all"));
	}

	@Test
	void invalidOrAmbiguousChannelNamesAreRejected() {
		assertThrows(IllegalArgumentException.class,
				() -> BaselineServer.validateChannelNames("Community", "all"));
		assertThrows(IllegalArgumentException.class,
				() -> BaselineServer.validateChannelNames("community", "bad/name"));
		assertThrows(IllegalArgumentException.class,
				() -> BaselineServer.validateChannelNames("a".repeat(129), "all"));
		BaselineServer.validateChannelNames("same", "same");
	}
}
