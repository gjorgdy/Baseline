package eu.hexasis.baseline.protocol;

import java.util.List;
import java.util.UUID;

/** Current profile and whitelist decision returned for a Minecraft login attempt. */
public record BaselinePlayerLoginResult(
		UUID requestId, UUID playerId, String username, String nickname, String colour, boolean whitelisted,
		List<BaselineRole> roles) {
	public BaselinePlayerLoginResult {
		roles = List.copyOf(roles);
	}
}