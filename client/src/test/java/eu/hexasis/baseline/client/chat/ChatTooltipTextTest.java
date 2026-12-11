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
	void formatsDiscordOriginUsernamesAndChannelOrigin() {
		BaselineChatMessage message = chatMessage("Discord", "alex_discord");

		assertEquals("survival/general", message.channel());
		assertEquals("sent from Discord", ChatTooltipText.channelOrigin(message));
		assertEquals("Nickname: Alex\nDiscord: alex_discord\nMinecraft: -",
				ChatTooltipText.forChatMessage(message));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-002")
	void formatsMinecraftOriginUsernames() {
		assertEquals("Nickname: Alex\nDiscord: -\nMinecraft: alex_mc",
				ChatTooltipText.forChatMessage(chatMessage("Minecraft", "alex_mc")));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-003")
	void usesDashWhenTheSourceUsernameIsMissing() {
		assertEquals("Nickname: Alex\nDiscord: -\nMinecraft: -",
				ChatTooltipText.forChatMessage(chatMessage("Discord", null)));
	}

	@Test
	@Tag("TestID=VCS-UT-CHT-004")
	void formatsPrivateMinecraftSenderDetails() {
		assertEquals("Nickname: Alex\nDiscord: -\nMinecraft: alex_mc",
				ChatTooltipText.forMinecraftPlayer("Alex", "alex_mc"));
	}

	private static BaselineChatMessage chatMessage(String platform, String username) {
		return new BaselineChatMessage(
				"survival", "Survival", "survival/general", ALEX, "Hello", platform, username);
	}
}