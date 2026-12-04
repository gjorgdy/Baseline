package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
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
				"survival", "Survival", "baseline/survival", user, "Hello");

		assertEquals(chat, BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat)));
	}

	@Test
	void chatSupportsNullNicknameAndEmptyLinks() {
		BaselineUser user = new BaselineUser(UUID.randomUUID(), null, Map.of());
		BaselineChatMessage chat = new BaselineChatMessage(
				"survival", "Survival", "baseline/survival", user, "Hello");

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
				"survival", "Survival", "baseline/survival", user, "Hello");

		assertEquals(chat, BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat)));
	}

	@Test
	void chatRoundTripsOriginPlatformAndUsername() {
		BaselineChatMessage chat = new BaselineChatMessage(
				"discord", "Discord", "baseline/global",
				new BaselineUser(UUID.randomUUID(), "Jordy", Map.of("discord", "123456789012345678")),
				"Hello", "Discord", "jordy#1234");

		assertEquals(chat, BaselineProtocol.decodeChat(BaselineProtocol.encodeChat(chat)));
	}

	@Test
	void convertsEscapedNewlinesForChatDelivery() {
		assertEquals("first\nsecond", BaselineProtocol.normalizeEscapedNewlines("first\\nsecond"));
	}
}
