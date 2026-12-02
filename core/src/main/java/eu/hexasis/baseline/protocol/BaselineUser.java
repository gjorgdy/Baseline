package eu.hexasis.baseline.protocol;

import java.util.Map;
import java.util.UUID;

public record BaselineUser(UUID id, String nickname, Map<String, String> links, String roleColor) {
	public BaselineUser(UUID id, String nickname, Map<String, String> links) {
		this(id, nickname, links, null);
	}

	public BaselineUser {
		links = Map.copyOf(links);
	}

	public String displayName() {
		if (nickname != null && !nickname.isBlank()) {
			return nickname;
		}
		return links.values().stream().findFirst().orElse(id.toString());
	}

	public UUID minecraftUuid() {
		String minecraftId = links.get("minecraft");
		if (minecraftId == null) {
			return null;
		}
		try {
			UUID uuid = UUID.fromString(minecraftId);
			return uuid.toString().equalsIgnoreCase(minecraftId) ? uuid : null;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
