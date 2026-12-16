package eu.hexasis.baseline.protocol;

import java.util.List;
import java.util.UUID;

public record BaselineServerStatus(
		String serverId,
		String serverName,
		long uptimeSeconds,
		int maxPlayers,
		List<Player> players,
		String platform) {
	public BaselineServerStatus(
			String serverId, String serverName, long uptimeSeconds, int maxPlayers, List<Player> players) {
		this(serverId, serverName, uptimeSeconds, maxPlayers, players, BaselinePlatform.MINECRAFT.id());
	}

	public BaselineServerStatus {
		players = List.copyOf(players);
		BaselinePlatform.fromId(platform);
	}

	public record Player(UUID id, String username, String ipAddress) {
		public Player(UUID id, String username) {
			this(id, username, null);
		}
	}
}
