package eu.hexasis.baseline.client.whitelist;

import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineSnapshotChunkAssembler;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reassembles the bounded chunks used to transfer a complete whitelist snapshot. */
public final class SnapshotAssembler {
	private final BaselineSnapshotChunkAssembler<BaselinePlayerProfile> chunks =
			new BaselineSnapshotChunkAssembler<>(
					BaselineProtocol.MAX_SYNC_CHUNKS, BaselineProtocol.WHITELIST_SYNC_CHUNK_SIZE, true);

	public synchronized List<BaselinePlayerProfile> accept(String receivedSnapshotId, int chunkIndex, int chunkCount,
			List<BaselinePlayerProfile> players) {
		List<BaselinePlayerProfile> completeSnapshot =
				chunks.accept(receivedSnapshotId, chunkIndex, chunkCount, players);
		if (completeSnapshot == null) {
			return null;
		}
		Map<UUID, BaselinePlayerProfile> profilesById = new LinkedHashMap<>();
		for (BaselinePlayerProfile profile : completeSnapshot) {
			if (profilesById.putIfAbsent(profile.uuid(), profile) != null) {
				throw new IllegalArgumentException("Whitelist snapshot contains a duplicate UUID");
			}
		}
		return List.copyOf(profilesById.values());
	}
}