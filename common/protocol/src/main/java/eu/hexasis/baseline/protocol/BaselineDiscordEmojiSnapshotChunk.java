package eu.hexasis.baseline.protocol;

import java.util.List;
import java.util.Objects;

/** One bounded chunk of the Discord guild emoji snapshot sent to a game server. */
public record BaselineDiscordEmojiSnapshotChunk(
		String snapshotId,
		int chunkIndex,
		int chunkCount,
		List<BaselineDiscordEmoji> emojis) {
	public BaselineDiscordEmojiSnapshotChunk {
		if (snapshotId == null || snapshotId.isBlank() || snapshotId.length() > 64
				|| chunkCount < 1 || chunkCount > BaselineProtocol.MAX_DISCORD_EMOJI_CHUNKS
				|| chunkIndex < 0 || chunkIndex >= chunkCount
				|| emojis == null || emojis.size() > BaselineProtocol.DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE
				|| emojis.stream().anyMatch(Objects::isNull)) {
			throw new IllegalArgumentException("Discord emoji snapshot chunk is invalid");
		}
		emojis = List.copyOf(emojis);
	}
}