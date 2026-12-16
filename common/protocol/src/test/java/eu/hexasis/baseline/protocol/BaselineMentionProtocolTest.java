package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineMentionProtocolTest {
	private static final UUID REQUEST_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	@Tag("TestID=VCS-UT-MEN-001")
	void roundTripsCorrelatedMentionFramesWithSafeSuggestionFields() {
		BaselineMentionQuery query = new BaselineMentionQuery(REQUEST_ID, "Al");
		String encodedQuery = BaselineProtocol.encodeMentionQuery(query);
		BaselineProtocol.Frame queryFrame = BaselineProtocol.parseFrame(encodedQuery);

		assertEquals("MENTION_QUERY", queryFrame.type());
		assertEquals(Set.of("request_id", "prefix"), queryFrame.data().keySet());
		assertEquals(query, BaselineProtocol.decodeMentionQuery(queryFrame));

		BaselineMentionSuggestions result = new BaselineMentionSuggestions(
				REQUEST_ID, List.of(new BaselineMentionSuggestion(ACCOUNT_ID, "Alex", "#55AAFF")));
		String encodedResult = BaselineProtocol.encodeMentionSuggestions(result);
		BaselineProtocol.Frame resultFrame = BaselineProtocol.parseFrame(encodedResult);

		assertEquals("MENTION_SUGGESTIONS", resultFrame.type());
		assertEquals(REQUEST_ID.toString(), resultFrame.data().get("request_id").getAsString());
		assertEquals(Set.of("account_id", "display_name", "role_color"),
				resultFrame.data().getAsJsonArray("suggestions").get(0).getAsJsonObject().keySet());
		assertEquals(result, BaselineProtocol.decodeMentionSuggestions(resultFrame));
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-002")
	void acceptsEmptyMentionPrefixesAndRejectsOtherInvalidPrefixesAndUncorrelatedFrameData() {
		assertEquals("", new BaselineMentionQuery(REQUEST_ID, "").prefix());
		assertThrows(IllegalArgumentException.class, () -> new BaselineMentionQuery(
				REQUEST_ID, "x".repeat(BaselineProtocol.MAX_MENTION_PREFIX_LENGTH + 1)));
		assertThrows(IllegalArgumentException.class, () -> new BaselineMentionQuery(REQUEST_ID, "Al\n"));
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.decodeMentionQuery(
				BaselineProtocol.parseFrame(BaselineProtocol.frame("MENTION_QUERY", Map.of(
						"request_id", "not-a-uuid", "prefix", "Al")))));
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.decodeMentionQuery(
				BaselineProtocol.parseFrame(BaselineProtocol.frame("OTHER", Map.of(
						"request_id", REQUEST_ID.toString(), "prefix", "Al")))));
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-003")
	void rejectsOversizedMalformedAndDuplicateSuggestionResults() {
		List<BaselineMentionSuggestion> tooMany = new ArrayList<>();
		for (int index = 0; index <= BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT; index++) {
			tooMany.add(new BaselineMentionSuggestion(new UUID(0, index + 10), "Player" + index));
		}
		assertThrows(IllegalArgumentException.class, () -> new BaselineMentionSuggestions(REQUEST_ID, tooMany));
		assertThrows(IllegalArgumentException.class, () -> new BaselineMentionSuggestion(ACCOUNT_ID, " "));
		assertThrows(IllegalArgumentException.class, () -> new BaselineMentionSuggestion(ACCOUNT_ID, "Bad\nName"));

		BaselineMentionSuggestion suggestion = new BaselineMentionSuggestion(ACCOUNT_ID, "Alex");
		assertThrows(IllegalArgumentException.class,
				() -> new BaselineMentionSuggestions(REQUEST_ID, List.of(suggestion, suggestion)));
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-004")
	void matchesPrefixesCaseInsensitivelyOnlyForDiscordLinkedUsers() {
		BaselineUser linked = new BaselineUser(ACCOUNT_ID, "Alex", Map.of("discord", "123456789"));
		BaselineUser unlinked = new BaselineUser(ACCOUNT_ID, "Alex", Map.of("minecraft", ACCOUNT_ID.toString()));
		BaselineUser invalidDiscordLink = new BaselineUser(ACCOUNT_ID, "Alex", Map.of("discord", "invalid"));

		assertTrue(BaselineMentionTags.matchesPrefix(linked, "aL"));
		assertTrue(BaselineMentionTags.matchesPrefix(linked, ""));
		assertFalse(BaselineMentionTags.matchesPrefix(linked, "lex"));
		assertFalse(BaselineMentionTags.matchesPrefix(unlinked, ""));
		assertFalse(BaselineMentionTags.matchesPrefix(unlinked, "Al"));
		assertFalse(BaselineMentionTags.matchesPrefix(invalidDiscordLink, "Al"));
	}

	@Test
	@Tag("TestID=VCS-UT-MNC-001")
	void acceptsOlderSuggestionFramesWithoutRoleColors() {
		BaselineProtocol.Frame legacyFrame = BaselineProtocol.parseFrame(BaselineProtocol.frame(
				"MENTION_SUGGESTIONS", Map.of(
						"request_id", REQUEST_ID.toString(),
						"suggestions", List.of(Map.of(
								"account_id", ACCOUNT_ID.toString(),
								"display_name", "Alex")))));

		BaselineMentionSuggestion suggestion = BaselineProtocol.decodeMentionSuggestions(legacyFrame)
				.suggestions().getFirst();
		assertEquals("#FFFFFF", suggestion.roleColor());
	}
}