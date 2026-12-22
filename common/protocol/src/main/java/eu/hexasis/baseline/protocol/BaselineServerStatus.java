package eu.hexasis.baseline.protocol;

import java.util.List;
import java.util.UUID;

public record BaselineServerStatus(
		String serverId,
		String serverName,
		long uptimeSeconds,
		long serverStartedAtMillis,
		int maxPlayers,
		List<Player> players,
		String platform) {
	public BaselineServerStatus(
			String serverId, String serverName, long uptimeSeconds, int maxPlayers, List<Player> players) {
		this(serverId, serverName, uptimeSeconds, estimatedStartTimestamp(uptimeSeconds),
				maxPlayers, players, BaselinePlatform.MINECRAFT.id());
	}

	public BaselineServerStatus(
			String serverId, String serverName, long uptimeSeconds, int maxPlayers,
			List<Player> players, String platform) {
		this(serverId, serverName, uptimeSeconds, estimatedStartTimestamp(uptimeSeconds),
				maxPlayers, players, platform);
	}

	public BaselineServerStatus {
		players = List.copyOf(players);
		BaselinePlatform.fromId(platform);
	}

	public long elapsedUptimeSeconds(long currentTimeMillis) {
		return currentTimeMillis <= serverStartedAtMillis
				? 0 : (currentTimeMillis - serverStartedAtMillis) / 1_000;
	}

	private static long estimatedStartTimestamp(long uptimeSeconds) {
		long nowMillis = System.currentTimeMillis();
		long elapsedSeconds = Math.max(0, uptimeSeconds);
		long elapsedMillis = Math.min(elapsedSeconds, nowMillis / 1_000) * 1_000;
		return nowMillis - elapsedMillis;
	}

	public record Player(UUID id, String username, String ipAddress) {
		public Player(UUID id, String username) {
			this(id, username, null);
		}
	}
}
