package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ChatTooltipTextTest {
	private static final BaselineUser ALEX = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", Map.of());

	@Test
	@Tag("TestID=VCS-UT-CHT-001")
	void formatsDiscordOriginAndAvailableUsername() {
		BaselineChatMessage message = chatMessage("discord", "Discord", "Discord", "alex_discord");

		assertEquals("sent from Discord", ChatTooltipText.channelOrigin(message));
		assertEquals("Alex\nDiscord: alex_discord",
				ChatTooltipText.forChatMessage(message));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-002")
	void usesServerNameForMinecraftOrigin() {
		BaselineChatMessage message = chatMessage("survival", "Survival", "Minecraft", "alex_mc");

		assertEquals("sent from Survival", ChatTooltipText.channelOrigin(message));
		assertEquals("Alex\nMinecraft: alex_mc", ChatTooltipText.forChatMessage(message));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-003")
	void omitsUnavailableUsernameRows() {
		assertEquals("Alex", ChatTooltipText.forChatMessage(
				chatMessage("discord", "Discord", "Discord", null)));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-004")
	void formatsPrivateMinecraftSenderDetails() {
		assertEquals("Alex\nMinecraft: alex_mc",
				ChatTooltipText.forMinecraftPlayer("Alex", "alex_mc"));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-005")
	void omitsUnavailablePrivateMinecraftUsername() {
		assertEquals("Alex", ChatTooltipText.forMinecraftPlayer("Alex", null));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-006")
	void formatsPrivateMessageOriginWithSourceServerName() {
		assertEquals("sent from Survival", ChatTooltipText.privateMessageOrigin("Survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-007")
	void usesMinecraftAsPrivateMessageOriginFallback() {
		assertEquals("sent from Minecraft", ChatTooltipText.privateMessageOrigin(null));
	}

	private static BaselineChatMessage chatMessage(
			String sourceServerId, String sourceServerName, String platform, String username) {
		return new BaselineChatMessage(
				sourceServerId, sourceServerName, sourceServerId + "/general", ALEX, "Hello", platform, username);
	}
}