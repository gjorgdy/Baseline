package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselineOnlinePlayer(String serverId, UUID playerId, String username, String platform) {
	public BaselineOnlinePlayer(String serverId, UUID playerId, String username) {
		this(serverId, playerId, username, BaselinePlatform.MINECRAFT.id());
	}
}