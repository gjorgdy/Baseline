package eu.hexasis.baseline.protocol;

import java.util.UUID;

/** A server request for the current player profile and whitelist decision; it carries no result data. */
public record BaselinePlayerLoginRequest(UUID requestId, UUID playerId, String username, String platform) {
	public BaselinePlayerLoginRequest(UUID requestId, UUID playerId, String username) {
		this(requestId, playerId, username, BaselinePlatform.MINECRAFT.id());
	}
}