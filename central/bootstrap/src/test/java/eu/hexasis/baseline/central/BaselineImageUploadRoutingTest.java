package eu.hexasis.baseline.central;

import eu.hexasis.baseline.client.chat.MarkdownParser;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineImageUploadRoutingTest {
	private static final String MEDIA_PROXY_URL =
			"https://media.discordapp.net/attachments/123/456/screenshot.png";

	@Test
	@Tag("TestID=VCS-UT-IMG-008")
	void allowsOnlyTheConnectedServerIdScopeAndConfiguredNetworkChannel() {
		assertTrue(BaselineServer.isAllowedImageUploadChannel(
				"survival/general", scopes(), "survival"));
		assertTrue(BaselineServer.isAllowedImageUploadChannel(
				"baseline/general", scopes(), "survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-009")
	void rejectsAnotherServersChannel() {
		assertFalse(BaselineServer.isAllowedImageUploadChannel(
				"creative/general", scopes(), "survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-010")
	void createsAChatEchoWithTheImageCaptionAndPlayerIdentity() {
		BaselineImageUploadMetadata metadata = metadata("The view from spawn");

		BaselineChatMessage message = BaselineServer.imageShareMessage(
				"survival", "Survival", metadata, MEDIA_PROXY_URL);

		assertEquals("survival-image-share", message.sourceServerId());
		assertEquals("Survival", message.sourceServerName());
		assertEquals("survival/general", message.channel());
		assertEquals(metadata.user(), message.user());
		assertEquals("The view from spawn [[screenshot.png]](" + MEDIA_PROXY_URL + ")", message.message());
		assertEquals("Minecraft", message.sourcePlatform());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-011")
	void describesAnImageShareWhenThereIsNoCaption() {
		BaselineChatMessage message = BaselineServer.imageShareMessage(
				"survival", "Survival", metadata(null), MEDIA_PROXY_URL);

		assertEquals("Shared an image: [[screenshot.png]](" + MEDIA_PROXY_URL + ")", message.message());
		assertTrue(MarkdownParser.parse(message.message()).stream().anyMatch(segment ->
				"[screenshot.png]".equals(segment.text()) && MEDIA_PROXY_URL.equals(segment.link())));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-023")
	void truncatesTheCaptionToFitTheFormattedImageLink() {
		BaselineChatMessage message = BaselineServer.imageShareMessage(
				"survival", "Survival", metadata("a".repeat(BaselineProtocol.MAX_MESSAGE_LENGTH)), MEDIA_PROXY_URL);

		assertEquals(BaselineProtocol.MAX_MESSAGE_LENGTH, message.message().length());
		assertTrue(message.message().endsWith("[[screenshot.png]](" + MEDIA_PROXY_URL + ")"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-022")
	void relaysTheDiscordMediaProxyUrlAfterAnImageUpload() {
		BaselineChatMessage message = BaselineServer.imageShareMessage(
				"survival", "Survival", metadata(null), MEDIA_PROXY_URL);

		assertTrue(message.message().contains(MEDIA_PROXY_URL));
		assertFalse(message.message().contains("[Shared image:"));
	}

	private static BaselineImageUploadMetadata metadata(String caption) {
		UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		BaselineUser user = new BaselineUser(playerId, "Alex", Map.of("minecraft", playerId.toString()));
		return new BaselineImageUploadMetadata(
				"survival/general", user, "screenshot.png", "image/png", caption, 8);
	}

	private static ChatScopeConfiguration scopes() {
		return new ChatScopeConfiguration("baseline", "general");
	}
}