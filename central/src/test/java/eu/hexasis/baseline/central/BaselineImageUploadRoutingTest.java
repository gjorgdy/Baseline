package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineImageUploadRoutingTest {
	@Test
	@Tag("TestID=VCS-UT-IMG-008")
	void allowsOnlyTheConnectedServerScopeAndConfiguredNetworkChannel() {
		assertTrue(BaselineServer.isAllowedImageUploadChannel(
				"vanilla/general", scopes(), "survival"));
		assertTrue(BaselineServer.isAllowedImageUploadChannel(
				"baseline/general", scopes(), "survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-009")
	void rejectsAnotherServersChannel() {
		assertFalse(BaselineServer.isAllowedImageUploadChannel(
				"aeronautics/general", scopes(), "survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-010")
	void createsAChatEchoWithTheImageCaptionAndPlayerIdentity() {
		BaselineImageUploadMetadata metadata = metadata("The view from spawn");

		BaselineChatMessage message = BaselineServer.imageShareMessage("survival", "Survival", metadata);

		assertEquals("survival-image-share", message.sourceServerId());
		assertEquals("Survival", message.sourceServerName());
		assertEquals("vanilla/general", message.channel());
		assertEquals(metadata.user(), message.user());
		assertEquals("The view from spawn [Shared image: screenshot.png]", message.message());
		assertEquals("Minecraft", message.sourcePlatform());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-011")
	void describesAnImageShareWhenThereIsNoCaption() {
		BaselineChatMessage message = BaselineServer.imageShareMessage("survival", "Survival", metadata(null));

		assertEquals("Shared an image: screenshot.png", message.message());
	}

	private static BaselineImageUploadMetadata metadata(String caption) {
		UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		BaselineUser user = new BaselineUser(playerId, "Alex", Map.of("minecraft", playerId.toString()));
		return new BaselineImageUploadMetadata(
				"vanilla/general", user, "screenshot.png", "image/png", caption, 8);
	}

	private static ChatScopeConfiguration scopes() {
		return new ChatScopeConfiguration("baseline", "general", Map.of(
				"survival", "vanilla", "creative", "aeronautics"));
	}
}