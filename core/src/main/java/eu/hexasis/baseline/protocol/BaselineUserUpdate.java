package eu.hexasis.baseline.protocol;

import java.util.List;
import java.util.UUID;

public record BaselineUserUpdate(
		UUID playerId, String username, String nickname, String roleColor, List<BaselineRole> roles, String platform) {
	public BaselineUserUpdate(UUID playerId, String username, String nickname, String roleColor, List<BaselineRole> roles) {
		this(playerId, username, nickname, roleColor, roles, BaselinePlatform.MINECRAFT.id());
	}

	public BaselineUserUpdate {
		roles = List.copyOf(roles);
		BaselinePlatform.fromId(platform);
	}
}