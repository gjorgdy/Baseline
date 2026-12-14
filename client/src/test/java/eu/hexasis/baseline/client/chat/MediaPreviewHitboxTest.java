package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaPreviewHitboxTest {
	@Test
	@Tag("TestID=VCS-UT-MVW-003")
	void exposesTheUrlTargetOfALoadingPlaceholderHitbox() {
		String url = "https://example.com/article";
		MediaPreviewHitbox hitbox = new MediaPreviewHitbox(10, 20, 30, 40, url);

		MediaPreviewHitboxes.replace(List.of(hitbox));
		try {
			assertEquals(url, hitbox.url());
			assertEquals(url, MediaPreviewHitboxes.findUrl(20, 30));
			assertNull(hitbox.preview());
			assertNull(MediaPreviewHitboxes.find(20, 30));
			assertTrue(hitbox.contains(20, 30));
		} finally {
			MediaPreviewHitboxes.clear();
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-027")
	void clipsTheWholeOpenGraphCardAsAClickableUrlTarget() {
		String url = "https://example.com/article";
		MediaPreviewHitbox hitbox = MediaPreviewHitboxes.clippedUrlHitbox(
				10, 20, 100, 50, 20, 30, 90, 60, url);

		assertEquals(url, hitbox.url());
		assertTrue(hitbox.contains(20, 30));
		assertTrue(hitbox.contains(89.9, 59.9));
		assertFalse(hitbox.contains(19.9, 40));
		assertFalse(hitbox.contains(40, 29.9));
		assertFalse(hitbox.contains(90, 60));
		assertNull(MediaPreviewHitboxes.clippedUrlHitbox(
				10, 20, 10, 10, 30, 40, 50, 60, url));
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-001")
	void containsOnlyCoordinatesInsideTheRenderedPreview() {
		ImagePreview preview = new ImagePreview("https://example.com/image.png",
				new ImageData(1, 1, new byte[]{1}));
		MediaPreviewHitbox hitbox = new MediaPreviewHitbox(10, 20, 30, 40, preview);

		assertTrue(hitbox.contains(10, 20));
		assertTrue(hitbox.contains(39.9, 59.9));
		assertFalse(hitbox.contains(40, 60));
		assertFalse(hitbox.contains(9.9, 20));
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-002")
	void identifiesMp4UrlsWithQueryParametersAsVideo() {
		ImageData image = new ImageData(1, 1, new byte[]{1});

		assertTrue(new ImagePreview("https://example.com/clip.MP4?token=abc", image).isVideo());
		assertFalse(new ImagePreview("https://example.com/loop.gif?token=abc", image).isVideo());
	}

}