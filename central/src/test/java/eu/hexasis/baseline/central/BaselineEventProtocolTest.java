package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineEventProtocolTest {
	@Test
	void eventRoundTripsEmbedFields() {
		BaselineEvent event = new BaselineEvent(
				"survival", "Survival", "baseline/survival",
				0x55AAFF, "Player joined", "https://example.com/icon.png",
				"https://example.com/image.png", "Alex joined the server");

		assertEquals(event, BaselineProtocol.decodeEvent(BaselineProtocol.encodeEvent(event)));
	}

	@Test
	void eventAllowsOptionalEmbedFieldsToBeAbsent() {
		String frame = BaselineProtocol.frame("EVENT", Map.of(
				"source_server_id", "survival",
				"source_server_name", "Survival",
				"channel", "baseline/survival",
				"color", 0x55AAFF,
				"title", "Player joined"));

		BaselineEvent event = BaselineProtocol.decodeEvent(frame);
		assertNull(event.icon());
		assertNull(event.image());
		assertNull(event.content());
	}

	@Test
	void eventRejectsInvalidEmbedFields() {
		BaselineEvent invalidColor = new BaselineEvent(
				"survival", "Survival", "baseline/survival", 0x1000000,
				"Player joined", null, null, null);
		BaselineEvent invalidUrl = new BaselineEvent(
				"survival", "Survival", "baseline/survival", 0x55AAFF,
				"Player joined", "javascript:alert(1)", null, null);

		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.validateEvent(invalidColor));
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.validateEvent(invalidUrl));
	}
}
