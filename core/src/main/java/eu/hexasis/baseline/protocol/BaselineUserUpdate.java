package eu.hexasis.baseline.protocol;

import java.util.List;
import java.util.UUID;

public record BaselineUserUpdate(
		UUID playerId, String username, String nickname, String roleColor, List<BaselineRole> roles) {
	public BaselineUserUpdate {
		roles = List.copyOf(roles);
	}
}