package eu.hexasis.baseline.protocol;

import java.util.UUID;

/** A linked Baseline account's safe-to-share identifier and mention display name. */
public record BaselineMentionSuggestion(UUID accountId, String displayName) {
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
	}
}