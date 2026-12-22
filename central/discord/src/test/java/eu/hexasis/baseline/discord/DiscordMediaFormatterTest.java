package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.UnicodeEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class DiscordMediaFormatterTest {
	private static final String MEDIA_ID = "123456789012345678";

	@Test
	@Tag("TestID=VCS-UT-DMF-001")
	void convertsStaticAndAnimatedEmojiMarkersToDiscordMentions() {
		String message = "[:wave:](https://cdn.discordapp.com/emojis/" + MEDIA_ID
				+ ".png?size=64) [:dance:](https://cdn.discordapp.com/emojis/" + MEDIA_ID + ".gif?size=64)";

		assertEquals("<:wave:" + MEDIA_ID + "> <a:dance:" + MEDIA_ID + ">",
				DiscordMediaFormatter.toDiscordChatContent(message));
	}

	@Test
	@Tag("TestID=VCS-UT-DMF-002")
	void keepsStickerFallbackAndPublishesItsSafeImageUrl() {
		String imageUrl = "https://cdn.discordapp.com/stickers/" + MEDIA_ID + ".png?size=256";

		assertEquals("[Sticker: cool dog] " + imageUrl,
				DiscordMediaFormatter.toDiscordChatContent("[[sticker_cool_dog]](" + imageUrl + ")"));
	}

	@Test
	@Tag("TestID=VCS-UT-DMF-003")
	void leavesMalformedAndUntrustedMarkersAsReadableText() {
		String message = "[:wave:](https://cdn.discordapp.com.evil.example/emojis/" + MEDIA_ID + ".png) "
				+ "[:wave:](https://cdn.discordapp.com/emojis/123.png) "
				+ "[[sticker_cool_dog]](https://cdn.discordapp.com/stickers/not-an-id.png) "
				+ "[[sticker_cool_dog]](https://cdn.discordapp.com/stickers/" + MEDIA_ID + ".svg) "
				+ "[:wave:](https://cdn.discordapp.com/emojis/" + MEDIA_ID + ".png";

		assertEquals(message, DiscordMediaFormatter.toDiscordChatContent(message));
	}

	@Test
	@Tag("TestID=VCS-UT-DMF-004")
	void doesNotConvertEscapedOrCodeSpanMarkers() {
		String emojiMarker = "[:wave:](https://cdn.discordapp.com/emojis/" + MEDIA_ID + ".png?size=64)";
		String message = "\\" + emojiMarker + " `" + emojiMarker + "`";

		assertEquals(message, DiscordMediaFormatter.toDiscordChatContent(message));
	}

	@Test
	@Tag("TestID=VCS-UT-DMF-005")
	void convertsPinnedTwemojiMarkersBackToTheirOriginalUnicodeSequence() {
		String imageUrl = UnicodeEmoji.imageUrl("❤️");

		assertEquals("❤️", DiscordMediaFormatter.toDiscordChatContent("[:heart:](" + imageUrl + ")"));
	}
}