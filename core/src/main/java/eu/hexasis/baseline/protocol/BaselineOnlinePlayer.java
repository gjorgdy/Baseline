package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselineOnlinePlayer(String serverId, UUID playerId, String username) {
}