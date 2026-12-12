package eu.hexasis.baseline.protocol;

import java.util.UUID;

/**
 * Shared UUID, nickname, and colour fields used by login-result and whitelist-snapshot payloads.
 * Login-specific username, whitelist decision, and roles remain separate.
 */
public record BaselinePlayerProfile(UUID uuid, String nickname, String colour) {
}