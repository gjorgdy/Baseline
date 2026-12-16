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
		return linkedUuid("minecraft");
	}

	public UUID hytaleUuid() {
		return linkedUuid("hytale");
	}

	private UUID linkedUuid(String platform) {
		String externalId = links.get(platform);
		if (externalId == null) {
			return null;
		}
		try {
			UUID uuid = UUID.fromString(externalId);
			return uuid.toString().equalsIgnoreCase(externalId) ? uuid : null;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
