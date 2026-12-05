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
	void allowsOnlyTheConnectedServerChannelAndConfiguredGlobalChannel() {
		assertTrue(BaselineServer.isAllowedImageUploadChannel(
				"baseline/survival", "baseline", "global", "survival"));
		assertTrue(BaselineServer.isAllowedImageUploadChannel(
				"baseline/global", "baseline", "global", "survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-009")
	void rejectsAnotherServersChannel() {
		assertFalse(BaselineServer.isAllowedImageUploadChannel(
				"baseline/creative", "baseline", "global", "survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-010")
	void createsAChatEchoWithTheImageCaptionAndPlayerIdentity() {
		BaselineImageUploadMetadata metadata = metadata("The view from spawn");

		BaselineChatMessage message = BaselineServer.imageShareMessage("survival", "Survival", metadata);

		assertEquals("survival-image-share", message.sourceServerId());
		assertEquals("Survival", message.sourceServerName());
		assertEquals("baseline/survival", message.channel());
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
				"baseline/survival", user, "screenshot.png", "image/png", caption, 8);
	}
}