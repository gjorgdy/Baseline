package eu.hexasis.baseline.protocol;

import java.util.UUID;

/** A server's authoritative profile and access lookup for a player attempting to join. */
public record BaselinePlayerLoginRequest(UUID requestId, UUID playerId, String username) {
}