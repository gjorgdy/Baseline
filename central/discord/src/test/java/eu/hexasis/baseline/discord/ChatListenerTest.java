package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.entities.EmbedType;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.sticker.Sticker.StickerFormat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatListenerTest {
	@Test
	@Tag("TestID:VCS-UT-DIS-012")
	void prefersDiscordProxyTenorVideoUrl() {
		String mediaUrl = "https://media.tenor.com/example/tenor.mp4";
		String proxyUrl = "https://media.discordapp.net/external/abc123/https/media.tenor.com/example/tenor.mp4"
				+ "?width=640&height=360";
		var embed = tenorVideoEmbed("https://tenor.com/view/dance-gif-123", mediaUrl, proxyUrl);

		assertEquals(proxyUrl, ChatListener.gifMediaUrl(embed));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-013")
	void extractsVideoFromTenorMediaHostEmbed() {
		String mediaUrl = "https://media.tenor.com/example/tenor.mp4";
		var embed = tenorVideoEmbed(mediaUrl, mediaUrl, mediaUrl);

		assertEquals(mediaUrl, ChatListener.gifMediaUrl(embed));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-014")
	void removesResolvedTenorSourceLinkFromMessage() {
		String sourceUrl = "https://tenor.com/view/titanfall-titanfall2-titanfall-bread-cooper-jack-cooper-gif-24660089";
		String mediaUrl = "https://media.tenor.com/vgVZZ1Cka3oAAAPo/titanfall-titanfall2.mp4";
		String proxyUrl = "https://media.discordapp.net/external/example/https/media.tenor.com/video.mp4?width=640&height=360";
		var embed = tenorVideoEmbed(sourceUrl, mediaUrl, proxyUrl);
		List<MediaLink> mediaLinks = new ArrayList<>();

		String message = ChatListener.collectEmbedMediaAndRemoveSourceLinks(
				sourceUrl, List.of(embed), mediaLinks);

		assertEquals("", message);
		assertEquals(List.of(new MediaLink("video.mp4", proxyUrl)), mediaLinks);
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-015")
	void removesResolvedGiphySourceLinkAndPreservesOtherLinks() {
		String sourceUrl = "https://giphy.com/gifs/example-gif-abc123";
		String mediaUrl = "https://media0.giphy.com/media/abc123/giphy.mp4";
		String proxyUrl = "https://media.discordapp.net/external/example/https/media0.giphy.com/giphy.mp4?width=640&height=360";
		var embed = tenorVideoEmbed(sourceUrl, mediaUrl, proxyUrl);
		List<MediaLink> mediaLinks = new ArrayList<>();

		String message = ChatListener.collectEmbedMediaAndRemoveSourceLinks(
				"See https://example.com and " + sourceUrl, List.of(embed), mediaLinks);

		assertEquals("See https://example.com and", message);
		assertEquals(List.of(new MediaLink("giphy.mp4", proxyUrl)), mediaLinks);
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-017")
	void removesResolvedKlipySourceLinkAndKeepsPlayableMediaUrl() {
		String sourceUrl = "https://klipy.com/gifs/cute-cat-cat-cute-animals-gif-123";
		String mediaUrl = "https://media.klipy.com/example/cute-cat.mp4";
		String proxyUrl = "https://media.discordapp.net/external/example/https/media.klipy.com/example/cute-cat.mp4?width=640&height=360";
		var embed = tenorVideoEmbed(sourceUrl, mediaUrl, proxyUrl);
		List<MediaLink> mediaLinks = new ArrayList<>();

		String message = ChatListener.collectEmbedMediaAndRemoveSourceLinks(
				"Watch this " + sourceUrl, List.of(embed), mediaLinks);

		assertEquals("Watch this", message);
		assertEquals(List.of(new MediaLink("cute-cat.mp4", proxyUrl)), mediaLinks);
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-016")
	void keepsTenorSourceLinkWhenNoPreviewMediaCanBeResolved() {
		String sourceUrl = "https://tenor.com/view/dance-gif-123";
		var embed = new MessageEmbed(sourceUrl, "Tenor GIF", null, EmbedType.VIDEO, null, 0,
				null, null, null, null, null, null, List.of());
		List<MediaLink> mediaLinks = new ArrayList<>();

		String message = ChatListener.collectEmbedMediaAndRemoveSourceLinks(
				sourceUrl, List.of(embed), mediaLinks);

		assertEquals(sourceUrl, message);
		assertEquals(List.of(), mediaLinks);
	}

	private static MessageEmbed tenorVideoEmbed(String embedUrl, String mediaUrl, String proxyUrl) {
		return new MessageEmbed(embedUrl, "Tenor GIF", null, EmbedType.VIDEO, null, 0,
				null, null, null, new MessageEmbed.VideoInfo(mediaUrl, proxyUrl, 640, 360),
				null, null, List.of());
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-006")
	void usesSignedProxyUrlForGifAttachments() {
		String originalUrl = "https://cdn.discordapp.com/attachments/844954262161457192/1568602828069412984/caption.gif";
		String proxyUrl = "https://media.discordapp.net/attachments/844954262161457192/1568602828069412984/"
				+ "caption.gif?ex=6b1554b9&is=6b140339&hm=0a256225e7e12fe0d557e6ec26830ad8e5c993e2aec0dc8270b1054728effaa7"
				+ "&width=1005&height=1536";

		assertEquals(proxyUrl, ChatListener.attachmentMediaUrl(
				proxyUrl, originalUrl, "caption.gif", "image/gif"));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-007")
	void fallsBackToOriginalUrlWhenGifProxyUrlIsUnavailable() {
		String originalUrl = "https://cdn.discordapp.com/attachments/844954262161457192/1568602828069412984/caption.gif";

		assertEquals(originalUrl, ChatListener.attachmentMediaUrl(
				null, originalUrl, "caption.gif", "image/gif"));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-008")
	void preservesOriginalUrlForNonGifAttachments() {
		String originalUrl = "https://cdn.discordapp.com/attachments/844954262161457192/image.png";
		String proxyUrl = "https://media.discordapp.net/attachments/844954262161457192/image.png?width=1005&height=1536";

		assertEquals(originalUrl, ChatListener.attachmentMediaUrl(
				proxyUrl, originalUrl, "image.png", "image/png"));
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-025")
	void formatsMediaLinksWithTheFilenameAsTheLinkedLabel() {
		String url = "https://cdn.discordapp.com/attachments/123/456/image.png";

		assertEquals("[[image.png]](" + url + ")", new MediaLink("image.png", url).toMarkdownLink());
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-018")
	void convertsStaticAndAnimatedCustomEmojiMentionsIntoReadableImageLinks() {
		String id = "123456789012345678";
		String raw = "Look <:wave:" + id + "> and <a:dance:" + id + ">";

		String message = ChatListener.replaceCustomEmojiMentions(
				"Look :wave: and :dance:", raw);

		assertEquals("Look [:wave:](https://cdn.discordapp.com/emojis/" + id
				+ ".png?size=64) and [:dance:](https://cdn.discordapp.com/emojis/" + id + ".gif?size=64)", message);
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-019")
	void leavesTypedEmojiNamesAloneWhenTheyPrecedeARealCustomEmoji() {
		String id = "123456789012345678";

		String message = ChatListener.replaceCustomEmojiMentions(
				":wave: then :wave:", ":wave: then <:wave:" + id + ">");

		assertEquals(":wave: then [:wave:](https://cdn.discordapp.com/emojis/" + id + ".png?size=64)", message);
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-020")
	void convertsSupportedStickerFormatsAndKeepsReadableFallbackForLottie() {
		String id = "123456789012345678";

		assertEquals("[[sticker_cool_dog]](https://cdn.discordapp.com/stickers/" + id + ".png?size=256)",
				ChatListener.stickerMessage("Cool Dog", id, StickerFormat.PNG));
		assertEquals("[[sticker_cool_dog]](https://cdn.discordapp.com/stickers/" + id + ".png?size=256)",
				ChatListener.stickerMessage("Cool Dog", id, StickerFormat.APNG));
		assertEquals("[[sticker_cool_dog]](https://cdn.discordapp.com/stickers/" + id + ".gif?size=256)",
				ChatListener.stickerMessage("Cool Dog", id, StickerFormat.GIF));
		assertEquals("[Sticker: cool_dog]",
				ChatListener.stickerMessage("Cool Dog", id, StickerFormat.LOTTIE));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-021")
	void prefersBaselineNicknameForReplyMetadata() {
		assertEquals("Baseline Alex", ChatListener.replyNickname("Baseline Alex", "alex_discord"));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-022")
	void usesDiscordNameFallbackAndBoundsReplyPreview() {
		String preview = "x".repeat(120);

		assertEquals("alex_discord", ChatListener.replyNickname(" ", "alex_discord"));
		assertEquals(preview + "...", ChatListener.replyPreview(preview + " more text"));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-023")
	void splitsLongMessageWithinLimitWithoutLosingWhitespace() {
		String message = "one two three four five six";
		List<String> chunks = MessageChunker.split(message, 10);

		assertTrue(chunks.size() > 1);
		assertTrue(chunks.stream().allMatch(chunk -> chunk.length() <= 10));
		assertEquals(message, String.join("", chunks));
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-024")
	void doesNotSplitSurrogatePairsAcrossChunks() {
		assertEquals(List.of("a", "😀", "b"), MessageChunker.split("a😀b", 2));
	}
}