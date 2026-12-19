package eu.hexasis.baseline.hytale;

import com.hypixel.hytale.server.core.Message;
import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class HytaleChatFormatterTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final Config CONFIG = new Config(URI.create("ws://127.0.0.1:25579/baseline"),
			"survival", "Survival", null, "H", "#55FFFF", "#55FF55", "#FFAA00",
			"#FF5555", "#AA55FF", null, false);

	@Test
	@Tag("TestID=VCS-UT-HYT-014")
	void formatsHytaleChannelRoleMarkdownAndMentionColors() {
		BaselineChatMessage chat = chatMessage(
				"survival/general", "**Hello** @Alex __underlined__ [docs](https://example.com)", null,
				Map.of("Alex", "#55FF55"));

		Message formatted = HytaleChatFormatter.format(CONFIG, chat, null);

		assertEquals("[H] Alex: Hello @Alex underlined docs", textOf(formatted));
		assertEquals("#55FFFF", componentWithText(formatted, "H").getColor());
		assertEquals("#12AB34", componentWithText(formatted, "Alex").getColor());
		assertEquals(Boolean.TRUE, componentWithText(formatted, "Hello").getFormattedMessage().bold);
		assertEquals("#55FF55", componentWithText(formatted, "@Alex").getColor());
		assertEquals(Boolean.TRUE, componentWithText(formatted, "underlined").getFormattedMessage().underlined);
		assertEquals("https://example.com", componentWithText(formatted, "docs").getFormattedMessage().link);
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-015")
	void formatsOfflineChannelAndReplyContextInHytaleStyle() {
		BaselineChatMessage chat = chatMessage("local/survival", "Hello", "Mira", Map.of());

		Message formatted = HytaleChatFormatter.format(CONFIG, chat, null);

		assertEquals("[/] Alex: (replying to Mira) Hello", textOf(formatted));
		assertEquals("#FF5555", componentWithText(formatted, "/").getColor());
		assertEquals("#555555", componentWithText(formatted, "(replying to Mira) ").getColor());
		assertEquals("#CCCCCC", componentWithText(formatted, "Hello").getColor());
	}

	private static BaselineChatMessage chatMessage(
			String channel, String text, String replyToNickname, Map<String, String> mentionColors) {
		return new BaselineChatMessage("survival", "Survival", channel,
				new BaselineUser(PLAYER_ID, "Alex", Map.of("hytale", PLAYER_ID.toString()), "#12AB34"),
				text, "Hytale", "HytaleAlex", replyToNickname, null, mentionColors);
	}

	private static String textOf(Message message) {
		StringBuilder text = new StringBuilder(message.getRawText() == null ? "" : message.getRawText());
		for (Message child : message.getChildren()) {
			text.append(textOf(child));
		}
		return text.toString();
	}

	private static Message componentWithText(Message message, String text) {
		if (text.equals(message.getRawText())) {
			return message;
		}
		return message.getChildren().stream()
				.map(child -> findComponentWithText(child, text))
				.filter(java.util.Objects::nonNull)
				.findFirst()
				.orElseThrow(() -> new AssertionError("No message component contains text: " + text));
	}

	private static Message findComponentWithText(Message message, String text) {
		if (text.equals(message.getRawText())) {
			return message;
		}
		return message.getChildren().stream()
				.map(child -> findComponentWithText(child, text))
				.filter(java.util.Objects::nonNull)
				.findFirst()
				.orElse(null);
	}
}