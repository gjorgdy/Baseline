package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.Tag;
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
				"https://example.com/image.png", "Alex joined the server", "Alex joined the game");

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
		assertNull(event.author());
		assertNull(event.authorColor());
	}

	@Test
	@Tag("TestID=VCS-UT-EVT-001")
	void eventRoundTripsOptionalAuthorColor() {
		BaselineEvent event = new BaselineEvent(
				"survival", "Survival", "baseline/survival", 0x55AAFF,
				"Player died", null, null, "Alex fell from a high place", "Alex", 0x33CC77);

		assertEquals(event, BaselineProtocol.decodeEvent(BaselineProtocol.encodeEvent(event)));
	}

	@Test
	void eventRejectsInvalidEmbedFields() {
		BaselineEvent invalidColor = new BaselineEvent(
				"survival", "Survival", "baseline/survival", 0x1000000,
				"Player joined", null, null, null);
		BaselineEvent invalidUrl = new BaselineEvent(
				"survival", "Survival", "baseline/survival", 0x55AAFF,
				"Player joined", "javascript:alert(1)", null, null);
		BaselineEvent invalidAuthor = new BaselineEvent(
				"survival", "Survival", "baseline/survival", 0x55AAFF,
				"Player joined", null, null, null, " ");

		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.validateEvent(invalidColor));
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.validateEvent(invalidUrl));
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.validateEvent(invalidAuthor));
	}

	@Test
	void centralConsoleExamplesMatchMinecraftEvents() {
		BaselineEvent joined = BaselineServer.consoleEvent("join", "baseline/survival", "Alex");
		BaselineEvent left = BaselineServer.consoleEvent("leave", "baseline/survival", "Alex");
		BaselineEvent died = BaselineServer.consoleEvent(
				"death", "baseline/survival", "Alex was slain by Zombie");
		BaselineEvent advancement = BaselineServer.consoleEvent(
				"advancement", "baseline/survival", "Alex Stone Age");

		assertEquals("Player joined", joined.title());
		assertEquals(0x55FF55, joined.color());
		assertEquals("Alex joined the server", joined.content());
		assertEquals("Player left", left.title());
		assertEquals(0xFFAA00, left.color());
		assertEquals("Alex left the server", left.content());
		assertEquals("Player died", died.title());
		assertEquals(0xFF5555, died.color());
		assertEquals("Alex was slain by Zombie", died.content());
		assertEquals("Advancement earned", advancement.title());
		assertEquals(0xAA55FF, advancement.color());
		assertEquals("Alex earned Stone Age", advancement.content());
		assertThrows(IllegalArgumentException.class,
				() -> BaselineServer.consoleEvent("advancement", "baseline/survival", "Alex"));
	}
}
