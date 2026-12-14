package eu.hexasis.baseline.protocol;

import java.util.UUID;

/** A linked Baseline account's safe-to-share identifier, mention display name, and role color. */
public record BaselineMentionSuggestion(UUID accountId, String displayName, String roleColor) {
	public BaselineMentionSuggestion(UUID accountId, String displayName) {
		this(accountId, displayName, "#FFFFFF");
	}

	public BaselineMentionSuggestion {
		if (accountId == null) {
			throw new IllegalArgumentException("Mention suggestion account ID must not be null");
		}
		if (displayName == null || displayName.isBlank()
				|| displayName.length() > BaselineProtocol.MAX_MENTION_DISPLAY_NAME_LENGTH
				|| displayName.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Mention suggestion display name must be 1-"
					+ BaselineProtocol.MAX_MENTION_DISPLAY_NAME_LENGTH + " non-blank characters without controls");
		}
		if (roleColor == null || !roleColor.matches("#[0-9A-Fa-f]{6}")) {
			throw new IllegalArgumentException("Mention suggestion role color must use #RRGGBB format");
		}
	}
}