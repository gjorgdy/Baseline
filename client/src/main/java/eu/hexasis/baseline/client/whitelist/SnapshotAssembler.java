package eu.hexasis.baseline.client.whitelist;

import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reassembles the bounded chunks used to transfer a complete whitelist snapshot. */
public final class SnapshotAssembler {
	private static final int MAX_CHUNKS = 1_000;
	private static final int MAX_PLAYERS_PER_CHUNK = BaselineProtocol.WHITELIST_SYNC_CHUNK_SIZE;

	private String snapshotId;
	private int expectedChunkCount;
	private final Map<Integer, List<BaselinePlayerProfile>> chunks = new HashMap<>();

	public synchronized List<BaselinePlayerProfile> accept(String receivedSnapshotId, int chunkIndex, int chunkCount,
			List<BaselinePlayerProfile> players) {
		if (receivedSnapshotId == null || receivedSnapshotId.isBlank()
				|| chunkCount < 1 || chunkCount > MAX_CHUNKS
				|| chunkIndex < 0 || chunkIndex >= chunkCount
				|| players == null || players.size() > MAX_PLAYERS_PER_CHUNK
				|| players.stream().anyMatch(java.util.Objects::isNull)) {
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
		List<BaselinePlayerProfile> previous = chunks.putIfAbsent(chunkIndex, List.copyOf(players));
		if (previous != null && !previous.equals(players)) {
			chunks.clear();
			snapshotId = null;
			throw new IllegalArgumentException("Whitelist snapshot contains a conflicting chunk");
		}
		if (chunks.size() != expectedChunkCount) {
			return null;
		}
		Map<UUID, BaselinePlayerProfile> completeSnapshot = new java.util.LinkedHashMap<>();
		for (int index = 0; index < expectedChunkCount; index++) {
			List<BaselinePlayerProfile> chunk = chunks.get(index);
			if (chunk == null) {
				return null;
			}
			for (BaselinePlayerProfile profile : chunk) {
				if (completeSnapshot.putIfAbsent(profile.uuid(), profile) != null) {
					chunks.clear();
					snapshotId = null;
					throw new IllegalArgumentException("Whitelist snapshot contains a duplicate UUID");
				}
			}
		}
		chunks.clear();
		snapshotId = null;
		expectedChunkCount = 0;
		return List.copyOf(completeSnapshot.values());
	}
}