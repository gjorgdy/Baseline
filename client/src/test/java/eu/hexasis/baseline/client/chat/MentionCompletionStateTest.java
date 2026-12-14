package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MentionCompletionStateTest {
	private static final long START_TIME_MILLIS = 1_000;

	@Test
	@Tag("TestID=VCS-UT-MEN-011")
	void debouncesQueriesForActiveTokensUsingMentionBoundaries() {
		MentionCompletionState state = new MentionCompletionState();
		String input = "hello @Al";
		int cursor = input.length();

		assertNull(state.update(input, cursor, START_TIME_MILLIS, true));
		assertNull(state.update(input, cursor,
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS - 1, true));
		BaselineMentionQuery query = state.update(input, cursor,
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS, true);

		assertEquals("Al", query.prefix());
		assertNull(state.update(input, cursor, START_TIME_MILLIS + 500, true));
		assertNull(state.update("player@Al", 9, START_TIME_MILLIS + 500, true));
		assertFalse(state.isVisible());
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-012")
	void rejectsSupersededResponsesAndAcceptsOnlyMatchingPrefixResults() {
		MentionCompletionState state = new MentionCompletionState();
		String olderInput = "@Al";
		BaselineMentionQuery olderQuery = state.update(olderInput, olderInput.length(), START_TIME_MILLIS, true);
		olderQuery = state.update(olderInput, olderInput.length(),
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS, true);
		String newerInput = "@Alex";
		BaselineMentionQuery newerQuery = state.update(newerInput, newerInput.length(),
				START_TIME_MILLIS + 250, true);
		newerQuery = state.update(newerInput, newerInput.length(), START_TIME_MILLIS + 450, true);

		assertFalse(state.accept(suggestions(olderQuery.requestId(), "Alice"),
				newerInput, newerInput.length(), true));
		assertTrue(state.accept(suggestions(newerQuery.requestId(), "Alexandra"),
				newerInput, newerInput.length(), true));
		assertEquals(List.of(new BaselineMentionSuggestion(accountId(1), "Alexandra")), state.suggestions());
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-013")
	void exposesTheActiveTokenRangeForNativeSuggestionReplacement() {
		MentionCompletionState state = new MentionCompletionState();
		String input = "hello @Al! and @Other";
		int cursor = input.indexOf('!');
		int tokenStart = input.indexOf("@Al");
		BaselineMentionQuery query = state.update(input, cursor, START_TIME_MILLIS, true);
		query = state.update(input, cursor, START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS, true);
		assertTrue(state.accept(new BaselineMentionSuggestions(query.requestId(), List.of(
				new BaselineMentionSuggestion(accountId(1), "Alice"),
				new BaselineMentionSuggestion(accountId(2), "Alina"))), input, cursor, true));

		assertEquals(tokenStart, state.tokenStart());
		assertEquals(input.indexOf('!'), state.tokenEnd());
		assertEquals(List.of(
				new BaselineMentionSuggestion(accountId(1), "Alice"),
				new BaselineMentionSuggestion(accountId(2), "Alina")), state.suggestions());
		assertTrue(state.isVisible());
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-014")
	void hidesSuggestionsWhenCursorLeavesTokenOrServerSupportDisappears() {
		MentionCompletionState state = new MentionCompletionState();
		String input = "@Alex";
		BaselineMentionQuery query = state.update(input, input.length(), START_TIME_MILLIS, true);
		query = state.update(input, input.length(), START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS,
				true);
		assertTrue(state.accept(suggestions(query.requestId(), "Alex"), input, input.length(), true));

		assertNull(state.update("@Alex message", 13, START_TIME_MILLIS + 500, true));
		assertFalse(state.isVisible());

		long reactivationTimeMillis = START_TIME_MILLIS + 600;
		assertNull(state.update(input, input.length(), reactivationTimeMillis, true));
		query = state.update(input, input.length(),
				reactivationTimeMillis + MentionCompletionState.QUERY_DEBOUNCE_MILLIS, true);
		assertNotNull(query);
		assertNull(state.update(input, input.length(), reactivationTimeMillis + 201, false));
		assertFalse(state.isVisible());
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-015")
	void rejectsInvalidCursorPositionsAndPrefixesBeyondTheProtocolLimit() {
		MentionCompletionState state = new MentionCompletionState();
		assertNull(state.update("@Alex", 6, START_TIME_MILLIS, true));

		String longInput = "@" + "x".repeat(BaselineProtocol.MAX_MENTION_PREFIX_LENGTH + 1);
		assertNull(state.update(longInput, longInput.length(), START_TIME_MILLIS, true));
		assertFalse(state.isVisible());
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-016")
	void keepsSuggestionsVisibleWhileAChangedPrefixQueryIsPending() {
		MentionCompletionState state = new MentionCompletionState();
		String initialInput = "@Al";
		BaselineMentionQuery initialQuery = state.update(
				initialInput, initialInput.length(), START_TIME_MILLIS, true);
		initialQuery = state.update(initialInput, initialInput.length(),
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS, true);
		List<BaselineMentionSuggestion> suggestions = List.of(
				new BaselineMentionSuggestion(accountId(1), "Alice"),
				new BaselineMentionSuggestion(accountId(2), "Alina"));
		assertTrue(state.accept(new BaselineMentionSuggestions(initialQuery.requestId(), suggestions),
				initialInput, initialInput.length(), true));

		String updatedInput = "@Ali";
		assertNull(state.update(updatedInput, updatedInput.length(),
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS + 50, true));

		assertTrue(state.isVisible());
		assertEquals(suggestions, state.suggestions());
		BaselineMentionQuery updatedQuery = state.update(updatedInput, updatedInput.length(),
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS * 2 + 50, true);
		assertEquals("Ali", updatedQuery.prefix());

		String anotherToken = "@Ali and @O";
		state.update(anotherToken, anotherToken.length(),
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS * 2 + 60, true);
		assertFalse(state.isVisible());
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-017")
	void requestsSuggestionsForAnEmptyPrefixAfterTypingAt() {
		MentionCompletionState state = new MentionCompletionState();
		String input = "@";

		assertNull(state.update(input, input.length(), START_TIME_MILLIS, true));
		BaselineMentionQuery query = state.update(input, input.length(),
				START_TIME_MILLIS + MentionCompletionState.QUERY_DEBOUNCE_MILLIS, true);

		assertNotNull(query);
		assertEquals("", query.prefix());
	}

	private static BaselineMentionSuggestions suggestions(UUID requestId, String... names) {
		List<BaselineMentionSuggestion> suggestions = new java.util.ArrayList<>();
		for (int index = 0; index < names.length; index++) {
			suggestions.add(new BaselineMentionSuggestion(accountId(index + 1), names[index]));
		}
		return new BaselineMentionSuggestions(requestId, suggestions);
	}

	private static UUID accountId(int index) {
		return new UUID(0, index);
	}
}