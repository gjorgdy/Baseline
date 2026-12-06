package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.client.image.ScreenshotShareState;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatImagePreviewsTest {
	@Test
	@Tag("TestID=VCS-UT-MVW-012")
	void countsMediaSlotsWithoutStartingDownloads() {
		String url = "https://example.com/slot-count/" + UUID.randomUUID() + ".gif";

		assertEquals(1, ChatImagePreviews.countSlots(List.of(url), List.of()));
		assertFalse(ChatImageCache.isPending(url));
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-001")
	void onlyTreatsDirectMediaFileUrlsAsPreviewCandidates() {
		assertFalse(ChatImagePreviews.isPreviewMediaUrl("https://youtu.be/N9reZMAKMzA"));
		assertFalse(ChatImagePreviews.isPreviewMediaUrl("https://youtube.com/watch?v=N9reZMAKMzA"));
		assertTrue(ChatImagePreviews.isPreviewMediaUrl(
				"https://media.discordapp.net/attachments/1/2/caption.gif?ex=6b14229e&is=6b12d11e&hm=abc"));
		assertTrue(ChatImagePreviews.isPreviewMediaUrl(
				"https://images-ext-1.discordapp.net/external/hash/https/media.tenor.com/video.mp4"));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-015")
	void loadsTheRegisteredScreenshotForCaptureAndShareChatMessages(@TempDir Path tempDir)
			throws IOException, InterruptedException {
		Path screenshot = tempDir.resolve("post-share-preview.png");
		assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", screenshot.toFile()));
		assertNotNull(ScreenshotShareState.registerShareableScreenshot(screenshot));

		ChatImagePreview preview = null;
		long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
		while (preview == null && System.nanoTime() < timeout) {
			List<ChatImagePreview> previews =
					ChatImagePreviews.find(List.of("Screenshot saved to post-share-preview.png"), 1);
			if (!previews.isEmpty()) {
				preview = previews.getFirst();
			} else {
				Thread.sleep(10);
			}
		}

		assertNotNull(preview);
		assertTrue(preview.url().startsWith("baseline-local-image:///"));
		assertTrue(preview.width() > 0);
		assertFalse(ChatImagePreviews.find(
				List.of("The view from spawn [Shared image: post-share-preview.png]"), 1).isEmpty());
	}
}
