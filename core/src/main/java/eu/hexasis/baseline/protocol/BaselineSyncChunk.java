package eu.hexasis.baseline.protocol;

import java.util.List;

/** One chunk of the complete initial online-player snapshot; later changes use presence deltas. */
public record BaselineSyncChunk(
		String snapshotId,
		int chunkIndex,
		int chunkCount,
		List<BaselineOnlinePlayer> onlinePlayers) {
	public BaselineSyncChunk {
		onlinePlayers = List.copyOf(onlinePlayers);
	}
}