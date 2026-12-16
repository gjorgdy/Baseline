package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DiscordStickerTest {
	private static final String STICKER_ID = "123456789012345678";

	@Test
	@Tag("TestID=VCS-UT-STK-001")
	void createsReadableStaticAndAnimatedStickerLinksWithSnakeCaseNames() {
		assertEquals("[[sticker_cool_dog]](https://cdn.discordapp.com/stickers/" + STICKER_ID
				+ ".png?size=256)", DiscordSticker.link("Cool Dog!", STICKER_ID, false));
		assertEquals("[[sticker_party_blob]](https://cdn.discordapp.com/stickers/" + STICKER_ID
				+ ".gif?size=256)", DiscordSticker.link("Party Blob", STICKER_ID, true));
	}

	@Test
	@Tag("TestID=VCS-UT-STK-002")
	void recognizesOnlyTrustedDiscordStickerImageLinks() {
		assertTrue(DiscordSticker.isLink("[sticker_cool_dog]",
				"https://cdn.discordapp.com/stickers/" + STICKER_ID + ".png?size=256"));
		assertFalse(DiscordSticker.isLink("[sticker_cool_dog]", "https://example.com/" + STICKER_ID + ".png"));
		assertFalse(DiscordSticker.isLink("[sticker_cool_dog]",
				"https://cdn.discordapp.com.evil.example/stickers/" + STICKER_ID + ".png"));
		assertFalse(DiscordSticker.isLink("[sticker_cool_dog]",
				"https://cdn.discordapp.com/stickers/" + STICKER_ID + ".json"));
	}

	@Test
	@Tag("TestID=VCS-UT-STK-003")
	void identifiesMessagesContainingOnlyOneStickerAfterTheSenderPrefix() {
		String stickerLabel = "[sticker_cool_dog]";
		String message = "[G] <Alex> " + stickerLabel;
		int stickerStart = message.indexOf(stickerLabel);

		assertTrue(DiscordSticker.isOnlyStickerMessage(message, stickerStart, message.length()));
		assertFalse(DiscordSticker.isOnlyStickerMessage(message + " hello", stickerStart,
				stickerStart + stickerLabel.length()));
		assertFalse(DiscordSticker.isOnlyStickerMessage(stickerLabel, 0, stickerLabel.length()));
	}
}