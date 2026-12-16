package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class DiscordMentionFormatterTest {
	private static final BaselineUser ALEX = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", Map.of("discord", "123456789012345678"));

	@Test
	@Tag("TestID=VCS-UT-MNT-007")
	void convertsLinkedBaselineTagsAndEscapesRawDiscordMentions() {
		String converted = DiscordMentionFormatter.toDiscordMentions(
				"Hi @Alex, not @Alexander or <@123456789012345679>.", List.of(ALEX));

		assertEquals("Hi <@123456789012345678>, not @\u200BAlexander or <@\u200B123456789012345679>.", converted);
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-012")
	void suppressesUnlinkedMentionSyntaxWithoutChangingEmailAddresses() {
		String converted = DiscordMentionFormatter.toDiscordMentions(
				"Contact @Unlinked and mail@unlinked.example", List.of(ALEX));

		assertEquals("Contact @\u200BUnlinked and mail@unlinked.example", converted);
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-008")
	void convertsLinkedDiscordMentionsToBaselineTags() {
		String converted = DiscordMentionFormatter.toBaselineMentions(
				"Hi @AlexDisplay and @AlexDisplay.", "Hi <@123456789012345678> and <@!123456789012345678>.",
				Map.of("123456789012345678", "AlexDisplay"), Map.of("123456789012345678", "Alex"));

		assertEquals("Hi @Alex and @Alex.", converted);
	}
}