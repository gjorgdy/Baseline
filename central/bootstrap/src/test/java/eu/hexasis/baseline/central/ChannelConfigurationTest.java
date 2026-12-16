package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChannelConfigurationTest {
	@Test
	void customChannelNamesAreValidatedAndApplied() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("community", "all");
		BaselineServer.validateChannelNames("community", "all");

		assertTrue(BaselineProtocol.isGlobalChannel("community/all", "community", "all"));
		assertFalse(BaselineProtocol.isGlobalChannel("baseline/general", "community", "all"));
		assertEquals(BaselineProtocol.GLOBAL_COLOR_HEX,
				BaselineProtocol.channelColorHex("community/all", "community", "all"));
		assertEquals("community/all", scopes.globalChannel());
		assertEquals("survival/all", scopes.serverChannel("survival"));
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

	@Test
	@Tag("TestID=VCS-UT-SCP-005")
	void scopedGeneralChannelsUseStableScopeColorsAndLabels() {
		assertEquals("S", BaselineProtocol.channelLabel("survival/general", "baseline", "general"));
		assertEquals("G", BaselineProtocol.channelLabel("baseline/general", "baseline", "general"));
		assertEquals(BaselineProtocol.serverColorHex("survival"),
				BaselineProtocol.channelColorHex("survival/general", "baseline", "general"));
		assertEquals(BaselineProtocol.GLOBAL_COLOR_HEX,
				BaselineProtocol.channelColorHex("baseline/general", "baseline", "general"));
	}
}
