package eu.hexasis.baseline.protocol;

import java.util.List;
import java.util.UUID;

/** Correlated response containing the current profile, whitelist decision, and roles for a login attempt. */
public record BaselinePlayerLoginResult(
		UUID requestId, UUID playerId, String username, String nickname, String colour, boolean whitelisted,
		List<BaselineRole> roles) {
	public BaselinePlayerLoginResult {
		roles = List.copyOf(roles);
	}
}