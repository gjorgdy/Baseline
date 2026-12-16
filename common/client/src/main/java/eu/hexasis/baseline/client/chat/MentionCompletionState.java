package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineMentionTags;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.List;
import java.util.UUID;

/** Tracks a debounced mention query and its correlated results for one chat screen. */
public final class MentionCompletionState {
	public static final long QUERY_DEBOUNCE_MILLIS = 200;

	private int tokenStart = -1;
	private int tokenEnd = -1;
	private String tokenPrefix;
	private long queryDueAtMillis;
	private UUID pendingRequestId;
	private boolean queryStarted;
	private List<BaselineMentionSuggestion> suggestions = List.of();

	/** Updates the active token and emits a request once its prefix has settled for the debounce period. */
	public BaselineMentionQuery update(String text, int cursorPosition, long nowMillis, boolean serverSupportsQueries) {
		int[] bounds = activeTokenBounds(text, cursorPosition);
		if (!serverSupportsQueries || bounds == null) {
			clear();
			return null;
		}
		String prefix = text.substring(bounds[0] + 1, cursorPosition);
		if (prefix.isEmpty() || prefix.length() > BaselineProtocol.MAX_MENTION_PREFIX_LENGTH) {
			clear();
			return null;
		}
		if (bounds[0] != tokenStart || bounds[1] != tokenEnd || !prefix.equals(tokenPrefix)) {
			boolean tokenChanged = bounds[0] != tokenStart;
			tokenStart = bounds[0];
			tokenEnd = bounds[1];
			tokenPrefix = prefix;
			queryDueAtMillis = nowMillis + QUERY_DEBOUNCE_MILLIS;
			pendingRequestId = null;
			queryStarted = false;
			if (tokenChanged) {
				suggestions = List.of();
			}
		}
		if (!queryStarted && nowMillis >= queryDueAtMillis) {
			pendingRequestId = UUID.randomUUID();
			queryStarted = true;
			return new BaselineMentionQuery(pendingRequestId, tokenPrefix);
		}
		return null;
	}

	/** Accepts a result only when its request and active token still match the current input. */
	public boolean accept(
			BaselineMentionSuggestions result, String text, int cursorPosition, boolean serverSupportsQueries) {
		if (!serverSupportsQueries || result == null || !matchesActiveToken(text, cursorPosition)
				|| pendingRequestId == null || !pendingRequestId.equals(result.requestId())) {
			return false;
		}
		suggestions = result.suggestions().stream()
				.filter(suggestion -> suggestion.displayName().regionMatches(
						true, 0, tokenPrefix, 0, tokenPrefix.length()))
				.limit(BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT)
				.toList();
		pendingRequestId = null;
		return !suggestions.isEmpty();
	}

	/** Clears the current token, pending result, and visible choices. */
	public void clear() {
		tokenStart = -1;
		tokenEnd = -1;
		tokenPrefix = null;
		queryDueAtMillis = 0;
		pendingRequestId = null;
		queryStarted = false;
		suggestions = List.of();
	}

	/** Returns whether at least one selectable suggestion is currently visible. */
	public boolean isVisible() {
		return !suggestions.isEmpty() && tokenStart >= 0;
	}

	/** Returns the immutable suggestions currently available for selection. */
	public List<BaselineMentionSuggestion> suggestions() {
		return suggestions;
	}

	/** Returns the start offset of the active mention token, or {@code -1} when none is active. */
	public int tokenStart() {
		return tokenStart;
	}

	/** Returns the end offset of the active mention token, or {@code -1} when none is active. */
	public int tokenEnd() {
		return tokenEnd;
	}

	private boolean matchesActiveToken(String text, int cursorPosition) {
		int[] bounds = activeTokenBounds(text, cursorPosition);
		return bounds != null && bounds[0] == tokenStart && bounds[1] == tokenEnd
				&& text.substring(bounds[0] + 1, cursorPosition).equals(tokenPrefix);
	}

	private static int[] activeTokenBounds(String text, int cursorPosition) {
		if (text == null || cursorPosition < 0 || cursorPosition > text.length()) {
			return null;
		}
		for (int start = text.lastIndexOf('@', cursorPosition - 1); start >= 0;
				start = text.lastIndexOf('@', start - 1)) {
			if (start > 0 && BaselineMentionTags.isNameCharacter(text.charAt(start - 1))) {
				continue;
			}
			int end = start + 1;
			while (end < text.length() && BaselineMentionTags.isNameCharacter(text.charAt(end))) {
				end++;
			}
			if (cursorPosition >= start + 1 && cursorPosition <= end) {
				return new int[]{start, end};
			}
		}
		return null;
	}
}