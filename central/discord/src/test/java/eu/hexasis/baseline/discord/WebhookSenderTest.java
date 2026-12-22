package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class WebhookSenderTest {
	@Test
	@Tag("TestID=VCS-UT-DIS-019")
	void usesConfiguredServerProfilePictureForEventWebhookWithoutFallback() {
		assertEquals("https://example.com/vanilla.png",
				WebhookSender.resolveServerWebhookAvatarUrl("https://example.com/vanilla.png"));
		assertNull(WebhookSender.resolveServerWebhookAvatarUrl(null));
		assertNull(WebhookSender.resolveServerWebhookAvatarUrl(" "));
	}

	@Test
	@Tag("TestID=VCS-UT-AVA-001")
	void prefersNativePlatformAvatarsBeforeDiscordFallback() {
		UUID accountId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		String playerId = "00000000-0000-0000-0000-000000000002";
		String discordAvatarUrl = "https://cdn.discordapp.com/avatars/123/avatar.png";
		String hytaleAvatarUrl = "https://api.hytl.skin/headshot/" + playerId;
		BaselineUser hytaleWithDiscord = new BaselineUser(accountId, "Alex",
				Map.of("hytale", playerId, "discord", "123"));
		BaselineUser hytaleWithoutDiscord = new BaselineUser(accountId, "Alex", Map.of("hytale", playerId));
		BaselineUser minecraftWithDiscord = new BaselineUser(accountId, "Alex",
				Map.of("minecraft", playerId, "discord", "123"));
		BaselineUser otherPlatformWithDiscord = new BaselineUser(accountId, "Alex",
				Map.of("unknown", playerId, "discord", "123"));

		assertEquals(hytaleAvatarUrl,
				WebhookSender.resolveChatAvatarUrl(hytaleWithDiscord, "Hytale", discordAvatarUrl));
		assertEquals(hytaleAvatarUrl,
				WebhookSender.resolveChatAvatarUrl(hytaleWithoutDiscord, "Hytale", null));
		assertEquals("https://render.crafty.gg/3d/head/" + playerId,
				WebhookSender.resolveChatAvatarUrl(minecraftWithDiscord, "Minecraft", discordAvatarUrl));
		assertEquals(discordAvatarUrl,
				WebhookSender.resolveChatAvatarUrl(otherPlatformWithDiscord, "Unknown", discordAvatarUrl));
		assertNull(WebhookSender.resolveChatAvatarUrl(otherPlatformWithDiscord, "Unknown", null));
	}

	@Test
	@Tag("TestID=VCS-UT-AVA-003")
	void selectsNativeAvatarForTheChatSourcePlatform() {
		UUID accountId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		String minecraftId = "00000000-0000-0000-0000-000000000002";
		String hytaleId = "00000000-0000-0000-0000-000000000003";
		String discordAvatarUrl = "https://cdn.discordapp.com/avatars/123/avatar.png";
		BaselineUser linkedUser = new BaselineUser(accountId, "Alex",
				Map.of("minecraft", minecraftId, "hytale", hytaleId, "discord", "123"));

		assertEquals("https://render.crafty.gg/3d/head/" + minecraftId,
				WebhookSender.resolveChatAvatarUrl(linkedUser, "Minecraft", discordAvatarUrl));
		assertEquals("https://api.hytl.skin/headshot/" + hytaleId,
				WebhookSender.resolveChatAvatarUrl(linkedUser, "Hytale", discordAvatarUrl));

		BaselineUser minecraftOnly = new BaselineUser(accountId, "Alex",
				Map.of("minecraft", minecraftId, "discord", "123"));
		assertEquals(discordAvatarUrl,
				WebhookSender.resolveChatAvatarUrl(minecraftOnly, "Hytale", discordAvatarUrl));
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-018")
	void formatsAdvancementEmbedTitlesInThirdPerson() {
		assertEmbedTitle("Advancement earned", "Alex has made the advancement");
		assertEmbedTitle("Goal reached", "Alex has reached the goal");
		assertEmbedTitle("Challenge completed", "Alex has completed the challenge");

		BaselineEvent legacyEvent = new BaselineEvent(
				"survival", "Survival", "global", 0x55FF55, "Advancement earned",
				null, null, "Alex earned Stone Age");
		assertEquals("Alex has made the advancement",
				WebhookSender.createEventEmbed(legacyEvent).getTitle());
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-020")
	void rendersJoinAndLeaveInAuthorWithoutTitleOrDescription() {
		assertPlayerLifecycleAuthor("Player joined", "Alex", "Alex joined the game", "Alex joined the game");
		assertPlayerLifecycleAuthor("Player left", "Alex", "Alex left the game", "Alex left the game");
		assertPlayerLifecycleAuthor(
				"Player joined", "Alexandra", "Alexandra joined the game", "Alexandra joined the game");
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-030")
	void rendersDimensionChangeAsLimeAuthorWithoutTitleOrDescription() {
		BaselineEvent event = new BaselineEvent(
				"survival", "Survival", "global", 0xADFF2F, "Dimension changed",
				null, null, "Alex changed dimension to Orbis", "Alex", 0x33CC77);

		var embed = WebhookSender.createEventEmbed(event);
		assertEquals("Alex changed dimension to Orbis", embed.getAuthor().getName());
		assertEquals(0xADFF2F, embed.getColor().getRGB() & 0xFFFFFF);
		assertNull(embed.getTitle());
		assertNull(embed.getDescription());
	}

	@Test
	@Tag("TestID=VCS-UT-AVA-002")
	void usesPlayerHeadshotForEventAuthorAndServerPictureForWebhook() {
		String hytaleAvatarUrl = "https://api.hytl.skin/headshot/00000000-0000-0000-0000-000000000001";
		String serverProfilePictureUrl = "https://example.com/survival.png";
		BaselineEvent event = new BaselineEvent(
				"hytale", "Hytale", "global", 0x55FF55, "Player died",
				hytaleAvatarUrl, null, "Alex died", "Alex", 0x33CC77);

		assertEquals(serverProfilePictureUrl,
				WebhookSender.resolveServerWebhookAvatarUrl(serverProfilePictureUrl));
		var embed = WebhookSender.createEventEmbed(event);
		assertEquals(hytaleAvatarUrl, embed.getAuthor().getIconUrl());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-023")
	void acceptsOnlyHttpsDiscordMediaProxyAttachmentUrls() {
		String proxyUrl = "https://media.discordapp.net/attachments/123/456/photo.png";

		assertEquals(Optional.of(proxyUrl), WebhookSender.findDiscordMediaProxyUrl(List.of(
				"https://cdn.discordapp.com/attachments/123/456/photo.png",
				"http://media.discordapp.net/attachments/123/456/photo.png",
				"https://media.discordapp.net.evil.example/attachments/123/456/photo.png",
				proxyUrl)));
		assertEquals(Optional.empty(), WebhookSender.findDiscordMediaProxyUrl(List.of(
				"https://cdn.discordapp.com/attachments/123/456/photo.png")));
		assertEquals(Optional.empty(), WebhookSender.findDiscordMediaProxyUrl(null));
	}

	private static void assertEmbedTitle(String advancementType, String expectedTitle) {
		BaselineEvent event = new BaselineEvent(
				"survival", "Survival", "global", 0x55FF55, advancementType,
				null, null, "## A New Beginning\nDescription", "Alex");

		var embed = WebhookSender.createEventEmbed(event);
		assertEquals(expectedTitle, embed.getTitle());
		assertEquals("## A New Beginning\nDescription", embed.getDescription());
	}

	private static void assertPlayerLifecycleAuthor(
			String eventTitle, String author, String content, String expectedAuthor) {
		BaselineEvent event = new BaselineEvent(
				"survival", "Survival", "global", 0x55FF55, eventTitle,
				null, null, content, author, 0x33CC77);

		var embed = WebhookSender.createEventEmbed(event);
		assertEquals(expectedAuthor, embed.getAuthor().getName());
		assertNull(embed.getTitle());
		assertNull(embed.getDescription());
	}
}