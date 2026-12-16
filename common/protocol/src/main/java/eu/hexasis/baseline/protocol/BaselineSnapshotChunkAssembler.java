package eu.hexasis.baseline.protocol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Reassembles chunks from either snapshot frame without changing their distinct entry types. */
public final class BaselineSnapshotChunkAssembler<T> {
	private final int maximumChunkCount;
	private final int maximumEntriesPerChunk;
	private final boolean allowIdenticalDuplicateChunks;
	private final Map<Integer, List<T>> chunks = new HashMap<>();
	private String snapshotId;
	private int expectedChunkCount;

	/**
	 * Creates an assembler with limits matching one snapshot protocol direction.
	 *
	 * @param maximumChunkCount the largest accepted number of chunks
	 * @param maximumEntriesPerChunk the largest accepted number of entries in one chunk
	 * @param allowIdenticalDuplicateChunks whether identical repeated chunks are ignored
	 */
	public BaselineSnapshotChunkAssembler(
			int maximumChunkCount, int maximumEntriesPerChunk, boolean allowIdenticalDuplicateChunks) {
		if (maximumChunkCount < 1 || maximumEntriesPerChunk < 1) {
			throw new IllegalArgumentException("Snapshot chunk limits must be positive");
		}
		this.maximumChunkCount = maximumChunkCount;
		this.maximumEntriesPerChunk = maximumEntriesPerChunk;
		this.allowIdenticalDuplicateChunks = allowIdenticalDuplicateChunks;
	}

	/**
	 * Adds a chunk and returns entries in chunk-index order when the snapshot is complete.
	 *
	 * @param receivedSnapshotId the identifier shared by all chunks in this snapshot
	 * @param chunkIndex the zero-based index of this chunk
	 * @param chunkCount the total number of chunks
	 * @param entries the entries carried by this chunk
	 * @return the complete immutable snapshot, or {@code null} while chunks are still missing
	 */
	public synchronized List<T> accept(String receivedSnapshotId, int chunkIndex, int chunkCount, List<T> entries) {
		if (receivedSnapshotId == null || receivedSnapshotId.isBlank()
				|| chunkCount < 1 || chunkCount > maximumChunkCount
				|| chunkIndex < 0 || chunkIndex >= chunkCount
				|| entries == null || entries.size() > maximumEntriesPerChunk
				|| entries.stream().anyMatch(Objects::isNull)) {
			throw new IllegalArgumentException("Invalid snapshot chunk");
		}
		if (!receivedSnapshotId.equals(snapshotId)) {
			reset();
			snapshotId = receivedSnapshotId;
			expectedChunkCount = chunkCount;
		} else if (chunkCount != expectedChunkCount) {
			reset();
			throw new IllegalArgumentException("Snapshot chunk count changed");
		}

		List<T> immutableEntries = List.copyOf(entries);
		List<T> previous = chunks.putIfAbsent(chunkIndex, immutableEntries);
		if (previous != null) {
			if (allowIdenticalDuplicateChunks && previous.equals(immutableEntries)) {
				return null;
			}
			if (allowIdenticalDuplicateChunks) {
				reset();
				throw new IllegalArgumentException("Snapshot contains a conflicting chunk");
			}
			throw new IllegalArgumentException("Snapshot contains a duplicate chunk");
		}
		if (chunks.size() != expectedChunkCount) {
			return null;
		}

		List<T> completeSnapshot = new ArrayList<>();
		for (int index = 0; index < expectedChunkCount; index++) {
			List<T> chunk = chunks.get(index);
			if (chunk == null) {
				return null;
			}
			completeSnapshot.addAll(chunk);
		}
		reset();
		return List.copyOf(completeSnapshot);
	}

	/** Clears any partial snapshot currently being assembled. */
	public synchronized void reset() {
		chunks.clear();
		snapshotId = null;
		expectedChunkCount = 0;
	}

	/** Returns whether this assembler currently holds a partial snapshot. */
	public synchronized boolean isAssembling() {
		return snapshotId != null;
	}

	static void validateChunkBounds(
			int chunkIndex, int chunkCount, int entryCount, int maximumEntriesPerChunk, String snapshotType) {
		if (chunkCount < 1 || chunkCount > BaselineProtocol.MAX_SYNC_CHUNKS
				|| chunkIndex < 0 || chunkIndex >= chunkCount || entryCount > maximumEntriesPerChunk) {
			throw new IllegalArgumentException(snapshotType + " snapshot chunk index, count, or size is invalid");
		}
	}
}