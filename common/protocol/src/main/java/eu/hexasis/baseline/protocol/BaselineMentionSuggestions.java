package eu.hexasis.baseline.protocol;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A correlated, bounded list of linked-user mention suggestions. */
public record BaselineMentionSuggestions(UUID requestId, List<BaselineMentionSuggestion> suggestions) {
	public BaselineMentionSuggestions {
		if (requestId == null) {
			throw new IllegalArgumentException("Mention suggestions request ID must not be null");
		}
		if (suggestions == null || suggestions.size() > BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT) {
			throw new IllegalArgumentException("Mention suggestions must contain at most "
					+ BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT + " entries");
		}
		Set<UUID> accountIds = new HashSet<>();
		for (BaselineMentionSuggestion suggestion : suggestions) {
			if (suggestion == null) {
				throw new IllegalArgumentException("Mention suggestions must not contain null entries");
			}
			if (!accountIds.add(suggestion.accountId())) {
				throw new IllegalArgumentException("Mention suggestions must not contain duplicate account IDs");
			}
		}
		suggestions = List.copyOf(suggestions);
	}
}