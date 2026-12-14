package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class BaselineChatProtocolTest {
	@Test
	void chatRoundTripsGenericUserIdentity() {
		BaselineUser user = new BaselineUser(
				UUID.fromString("00000000-0000-0000-0000-000000000001"),
				"Alex",
				Map.of("minecraft", "00000000-0000-0000-0000-000000000001",
						"discord", "123456789012345678"));
		BaselineChatMessage chat = new BaselineChatMessage(
				"survival", "Survival", "survival/general", user, "Hello");

		assertEquals(chat, BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat)));
	}

	@Test
	void chatSupportsNullNicknameAndEmptyLinks() {
		BaselineUser user = new BaselineUser(UUID.randomUUID(), null, Map.of());
		BaselineChatMessage chat = new BaselineChatMessage(
				"survival", "Survival", "survival/general", user, "Hello");

		BaselineChatMessage decoded = BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat));
		assertNull(decoded.user().nickname());
		assertEquals(Map.of(), decoded.user().links());
	}

	@Test
	void chatRoundTripsRoleColor() {
		BaselineUser user = new BaselineUser(
				UUID.fromString("00000000-0000-0000-0000-000000000001"),
				"Alex",
				Map.of("minecraft", "00000000-0000-0000-0000-000000000001"),
				"#55AAFF");
		BaselineChatMessage chat = new BaselineChatMessage(
				"survival", "Survival", "survival/general", user, "Hello");

		assertEquals(chat, BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat)));
	}

	@Test
	void chatRoundTripsOriginPlatformAndUsername() {
		BaselineChatMessage chat = new BaselineChatMessage(
				"discord", "Discord", "baseline/general",
				new BaselineUser(UUID.randomUUID(), "Jordy", Map.of("discord", "123456789012345678")),
				"Hello", "Discord", "jordy#1234");

		assertEquals(chat, BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat)));
	}

	@Test
	@Tag("TestID:VCS-UT-PRO-001")
	void chatRoundTripsReplyMetadataAsAdditionalFields() {
		BaselineChatMessage chat = new BaselineChatMessage(
				"discord", "Discord", "baseline/general",
				new BaselineUser(UUID.randomUUID(), "Jordy", Map.of("discord", "123456789012345678")),
				"Thanks!", "Discord", "jordy#1234", "Baseline Alex", "hello there");
		BaselineProtocol.Frame frame = BaselineProtocol.parseFrame(BaselineProtocol.encodeChat(chat));

		assertEquals("Baseline Alex", frame.data().get("reply_to_nickname").getAsString());
		assertEquals("hello there", frame.data().get("reply_to_message").getAsString());
		assertEquals(chat, BaselineProtocol.decodeChat(frame));
	}

	@Test
	@Tag("TestID:VCS-UT-PRO-002")
	void chatPayloadWithoutReplyMetadataRemainsCompatible() {
		BaselineChatMessage chat = new BaselineChatMessage(
				"discord", "Discord", "baseline/general",
				new BaselineUser(UUID.randomUUID(), "Jordy", Map.of()), "Hello", "Discord", "jordy#1234");
		BaselineChatMessage decoded = BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat));

		assertEquals(chat, decoded);
		assertNull(decoded.replyToNickname());
		assertNull(decoded.replyToMessage());
	}

	@Test
	@Tag("TestID=VCS-UT-MNC-002")
	void chatRoundTripsMentionColorsWithoutChangingMessageText() {
		BaselineChatMessage chat = new BaselineChatMessage(
				"discord", "Discord", "baseline/general",
				new BaselineUser(UUID.randomUUID(), "Jordy", Map.of("discord", "123456789012345678")),
				"Hello @Alex!").withMentionColors(Map.of("Alex", "#55AAFF"));

		BaselineChatMessage decoded = BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat));
		assertEquals("Hello @Alex!", decoded.message());
		assertEquals(Map.of("Alex", "#55AAFF"), decoded.mentionColors());
		assertEquals(chat, decoded);
	}

	@Test
	void convertsEscapedNewlinesForChatDelivery() {
		assertEquals("first\nsecond", BaselineProtocol.normalizeEscapedNewlines("first\\nsecond"));
	}
}
