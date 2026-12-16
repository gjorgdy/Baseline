package eu.hexasis.baseline.protocol;

import java.util.UUID;

/** A correlated request for linked-user mention suggestions matching a typed prefix. */
public record BaselineMentionQuery(UUID requestId, String prefix) {
	public BaselineMentionQuery {
		if (requestId == null) {
			throw new IllegalArgumentException("Mention query request ID must not be null");
		}
		if (prefix == null || prefix.length() > BaselineProtocol.MAX_MENTION_PREFIX_LENGTH
				|| prefix.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Mention query prefix must be 0-"
					+ BaselineProtocol.MAX_MENTION_PREFIX_LENGTH + " characters without control characters");
		}
	}
}