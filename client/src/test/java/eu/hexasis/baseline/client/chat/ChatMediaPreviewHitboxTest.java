package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatMediaPreviewHitboxTest {
	@Test
	@Tag("TestID=VCS-UT-MVW-003")
	void exposesTheUrlTargetOfALoadingPlaceholderHitbox() {
		String url = "https://example.com/article";
		ChatMediaPreviewHitbox hitbox = new ChatMediaPreviewHitbox(10, 20, 30, 40, url);

		ChatMediaPreviewHitboxes.replace(List.of(hitbox));
		try {
			assertEquals(url, hitbox.url());
			assertEquals(url, ChatMediaPreviewHitboxes.findUrl(20, 30));
			assertNull(hitbox.preview());
			assertNull(ChatMediaPreviewHitboxes.find(20, 30));
			assertTrue(hitbox.contains(20, 30));
		} finally {
			ChatMediaPreviewHitboxes.clear();
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-001")
	void containsOnlyCoordinatesInsideTheRenderedPreview() {
		ChatImagePreview preview = new ChatImagePreview("https://example.com/image.png",
				new ChatImageData(1, 1, new byte[]{1}));
		ChatMediaPreviewHitbox hitbox = new ChatMediaPreviewHitbox(10, 20, 30, 40, preview);

		assertTrue(hitbox.contains(10, 20));
		assertTrue(hitbox.contains(39.9, 59.9));
		assertFalse(hitbox.contains(40, 60));
		assertFalse(hitbox.contains(9.9, 20));
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-002")
	void identifiesMp4UrlsWithQueryParametersAsVideo() {
		ChatImageData image = new ChatImageData(1, 1, new byte[]{1});

		assertTrue(new ChatImagePreview("https://example.com/clip.MP4?token=abc", image).isVideo());
		assertFalse(new ChatImagePreview("https://example.com/loop.gif?token=abc", image).isVideo());
	}

}