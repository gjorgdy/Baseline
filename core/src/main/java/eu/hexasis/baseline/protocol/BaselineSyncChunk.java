package eu.hexasis.baseline.protocol;

import java.util.List;

public record BaselineSyncChunk(
		String snapshotId,
		int chunkIndex,
		int chunkCount,
		List<BaselineOnlinePlayer> onlinePlayers,
		List<BaselineUser> mentionUsers) {
	public BaselineSyncChunk {
		onlinePlayers = List.copyOf(onlinePlayers);
		mentionUsers = List.copyOf(mentionUsers);
	}
}