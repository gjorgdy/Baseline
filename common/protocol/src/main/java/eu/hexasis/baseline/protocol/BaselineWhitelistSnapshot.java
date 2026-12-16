package eu.hexasis.baseline.protocol;

import java.util.List;

/** One chunk of the authorized-player profile snapshot sent to a Minecraft server. */
public record BaselineWhitelistSnapshot(
		String serverId, String snapshotId, int chunkIndex, int chunkCount, List<BaselinePlayerProfile> players,
		String platform) {
	public BaselineWhitelistSnapshot(
			String serverId, String snapshotId, int chunkIndex, int chunkCount, List<BaselinePlayerProfile> players) {
		this(serverId, snapshotId, chunkIndex, chunkCount, players, BaselinePlatform.MINECRAFT.id());
	}

	public BaselineWhitelistSnapshot {
		players = List.copyOf(players);
		BaselinePlatform.fromId(platform);
	}
}