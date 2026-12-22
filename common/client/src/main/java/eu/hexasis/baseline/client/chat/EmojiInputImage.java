package eu.hexasis.baseline.client.chat;

/** An emoji artwork URL and the source text range it replaces while the player edits chat. */
public record EmojiInputImage(int start, int end, String imageUrl) {
}