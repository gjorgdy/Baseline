package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselineUserUpdate(UUID playerId, String username, String nickname, String roleColor) {
}