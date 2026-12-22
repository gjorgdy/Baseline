package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.UnicodeEmoji;

/** Provides shared sizing rules for emoji rendered in Minecraft chat. */
public final class EmojiRenderLayout {
	public static final int STANDALONE_CHAT_LINES = 3;
	private static final double INLINE_SCALE_FACTOR = 1.5D;

	private EmojiRenderLayout() {
	}

	/** Returns whether the URL identifies supported Unicode or custom Discord emoji artwork. */
	public static boolean isEmojiImageUrl(String url) {
		return DiscordEmoji.isImageUrl(url) || UnicodeEmoji.isImageUrl(url);
	}

	/** Returns the colon-delimited shortcode shown when emoji artwork is hovered, or null for other images. */
	public static String hoverTextForImageUrl(String url) {
		String id = DiscordEmoji.idFromImageUrl(url);
		if (id != null) {
			return ":" + id + ":";
		}
		String unicode = UnicodeEmoji.unicodeFromImageUrl(url);
		EmojiCompletion completion = EmojiCompletionState.matchUnicodeAt(unicode, 0);
		return completion != null && completion.unicode().equals(unicode) ? completion.shortcode() : null;
	}

	/** Returns the shortcode that selecting rendered emoji artwork should insert into the input. */
	public static String chatInputForImageUrl(String url, String label) {
		if (DiscordEmoji.isImageUrl(url)) {
			return DiscordEmoji.isLink(label, url) ? label : null;
		}
		if (!UnicodeEmoji.isImageUrl(url)) {
			return null;
		}
		return UnicodeEmoji.isLink(label, url) ? label : hoverTextForImageUrl(url);
	}

	/** Returns whether a rendered media image should receive an interactive hitbox. */
	public static boolean shouldCreateMediaHitbox(String url) {
		return url != null && !isEmojiImageUrl(url);
	}

	/** Returns the emoji's inline size at 1.5 times smaller than the normal image size. */
	public static int inlineImageSize(int normalSize, String url) {
		return isEmojiImageUrl(url)
				? Math.max(1, (int) Math.round(normalSize / INLINE_SCALE_FACTOR))
				: normalSize;
	}

	/** Returns the number of chat rows needed for media slots, using three rows for one standalone emoji. */
	public static int reservedChatLines(int mediaSlotCount, int normalLinesPerSlot, boolean standaloneEmoji) {
		if (mediaSlotCount <= 0) {
			return 0;
		}
		return standaloneEmoji && mediaSlotCount == 1
				? STANDALONE_CHAT_LINES
				: mediaSlotCount * normalLinesPerSlot;
	}

	/** Returns the chat-row count for a media slot in the supplied message. */
	public static int slotChatLines(int slotIndex, int normalLinesPerSlot, boolean standaloneEmoji) {
		return standaloneEmoji && slotIndex == 0 ? STANDALONE_CHAT_LINES : normalLinesPerSlot;
	}

	/** Returns the maximum unscaled image height, limiting a standalone emoji to three chat rows. */
	public static int maximumImageHeight(int lineHeight, int normalMaximumHeight, boolean standaloneEmoji) {
		return standaloneEmoji
				? Math.max(1, lineHeight * STANDALONE_CHAT_LINES)
				: normalMaximumHeight;
	}
}