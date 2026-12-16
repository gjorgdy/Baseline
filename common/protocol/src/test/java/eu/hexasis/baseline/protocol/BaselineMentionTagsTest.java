package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

final class BaselineMentionTagsTest {
	private static final BaselineUser ALEX = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", Map.of("discord", "123456789012345678"));
	private static final BaselineUser ALEX_SMITH = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000002"), "Alex Smith", Map.of("discord", "123456789012345679"));

	@Test
	@Tag("TestID=VCS-UT-MNT-001")
	void matchesTheLongestKnownNicknameAtTheMentionBoundary() {
		List<BaselineUser> users = List.of(ALEX, ALEX_SMITH);

		assertSame(ALEX_SMITH, BaselineMentionTags.findAt("Hi @Alex Smith!", 3, users));
		assertSame(ALEX, BaselineMentionTags.findAt("Hi @Alex!", 3, users));
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-002")
	void doesNotMatchAnEmailAddressOrNicknamePrefix() {
		assertNull(BaselineMentionTags.findAt("mail@Alex.example", 4, List.of(ALEX)));
		assertNull(BaselineMentionTags.findAt("@Alexander", 0, List.of(ALEX)));
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-003")
	void replacesKnownBaselineTagsWithDiscordMentionText() {
		String replaced = BaselineMentionTags.replaceTags(
				"Hello @Alex, not @Alexander.", List.of(ALEX),
				user -> "<@" + user.links().get("discord") + ">");

		assertEquals("Hello <@123456789012345678>, not @Alexander.", replaced);
	}
}