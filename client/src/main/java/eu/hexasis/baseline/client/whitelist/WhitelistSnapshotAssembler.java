package eu.hexasis.baseline.client.whitelist;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reassembles the bounded chunks used to transfer a complete whitelist snapshot. */
public final class WhitelistSnapshotAssembler {
	private static final int MAX_CHUNKS = 1_000;
	private static final int MAX_PLAYERS_PER_CHUNK = 200;

	private String snapshotId;
	private int expectedChunkCount;
	private final Map<Integer, List<UUID>> chunks = new HashMap<>();

	public synchronized Set<UUID> accept(String receivedSnapshotId, int chunkIndex, int chunkCount,
			List<UUID> playerIds) {
		if (receivedSnapshotId == null || receivedSnapshotId.isBlank()
				|| chunkCount < 1 || chunkCount > MAX_CHUNKS
				|| chunkIndex < 0 || chunkIndex >= chunkCount
				|| playerIds == null || playerIds.size() > MAX_PLAYERS_PER_CHUNK
				|| playerIds.stream().anyMatch(java.util.Objects::isNull)) {
			throw new IllegalArgumentException("Invalid whitelist snapshot chunk");
		}
		if (!receivedSnapshotId.equals(snapshotId)) {
			snapshotId = receivedSnapshotId;
			expectedChunkCount = chunkCount;
			chunks.clear();
		} else if (chunkCount != expectedChunkCount) {
			chunks.clear();
			snapshotId = null;
			throw new IllegalArgumentException("Whitelist snapshot chunk count changed");
		}
		List<UUID> previous = chunks.putIfAbsent(chunkIndex, List.copyOf(playerIds));
		if (previous != null && !previous.equals(playerIds)) {
			chunks.clear();
			snapshotId = null;
			throw new IllegalArgumentException("Whitelist snapshot contains a conflicting chunk");
		}
		if (chunks.size() != expectedChunkCount) {
			return null;
		}
		Set<UUID> completeSnapshot = new HashSet<>();
		for (int index = 0; index < expectedChunkCount; index++) {
			List<UUID> chunk = chunks.get(index);
			if (chunk == null) {
				return null;
			}
			completeSnapshot.addAll(chunk);
		}
		chunks.clear();
		snapshotId = null;
		expectedChunkCount = 0;
		return Set.copyOf(completeSnapshot);
	}
}