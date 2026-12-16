package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.protocol.DiscordEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImagePreviewsTest {
	@Test
	@Tag("TestID=VCS-UT-MVW-012")
	void countsMediaSlotsWithoutStartingDownloads() {
		String url = "https://example.com/slot-count/" + UUID.randomUUID() + ".gif";

		assertEquals(1, ImagePreviews.countSlots(List.of(url), List.of()));
		assertFalse(ImageCache.isPending(url));
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-001")
	void onlyTreatsDirectMediaFileUrlsAsPreviewCandidates() {
		assertFalse(ImagePreviews.isPreviewMediaUrl("https://youtu.be/N9reZMAKMzA"));
		assertFalse(ImagePreviews.isPreviewMediaUrl("https://youtube.com/watch?v=N9reZMAKMzA"));
		assertTrue(ImagePreviews.isPreviewMediaUrl(
				"https://media.discordapp.net/attachments/1/2/caption.gif?ex=6b14229e&is=6b12d11e&hm=abc"));
		assertTrue(ImagePreviews.isPreviewMediaUrl(
				"https://images-ext-1.discordapp.net/external/hash/https/media.tenor.com/video.mp4"));
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-004")
	void reservesInlineImageSlotsForDiscordEmojiAndGifProviderMedia() {
		String staticEmoji = DiscordEmoji.link("wave", "123456789012345678", false);
		String animatedEmoji = DiscordEmoji.link("dance", "123456789012345679", true);
		String tenorGif = "https://media.tenor.com/abc123/tenor.gif";
		String giphyVideo = "https://media.giphy.com/media/abc123/giphy.mp4";

		assertEquals(2, ImagePreviews.countSlots(List.of(staticEmoji + " " + animatedEmoji), List.of()));
		assertEquals(2, ImagePreviews.countSlots(List.of(tenorGif + " " + giphyVideo), List.of()));
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-026")
	void previewsTheDiscordImageLinkWhenItsFilenameMatchesALocalScreenshot(@TempDir Path tempDir)
			throws IOException {
		String fileName = "2026-12-13_22.05.46.png";
		String imageUrl = "https://media.discordapp.net/attachments/1577852608482246710/"
				+ "1581779211067068416/2026-12-13_22.05.46.png?ex=6b205a2f&is=6b1f08af"
				+ "&hm=cdb0258c690dbd4b251cc40db1779a3018391886e439335c4d5089be2679f5cb&";
		String sharedMessage = "Shared an image: [[" + fileName + "]](" + imageUrl + ")";
		Path localScreenshot = tempDir.resolve(fileName);
		assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png",
				localScreenshot.toFile()));
		assertNotNull(ScreenshotShareState.registerShareableScreenshot(localScreenshot));

		List<MarkdownParser.Segment> segments = MarkdownParser.parse(sharedMessage);
		String visibleMessage = segments.stream().map(MarkdownParser.Segment::text).reduce("", String::concat);
		List<String> clickableUrls = segments.stream().map(MarkdownParser.Segment::link)
				.filter(Objects::nonNull).toList();
		assertEquals("Shared an image: [" + fileName + "]", visibleMessage);
		assertEquals(List.of(imageUrl), clickableUrls);

		ImageCache.cacheImage(imageUrl, ImageCache.decodeImage(Files.readAllBytes(localScreenshot)));
		List<MediaPreviewSlot> slots = ImagePreviews.findSlots(List.of(visibleMessage), clickableUrls);

		assertEquals(1, ImagePreviews.countSlots(List.of(visibleMessage), clickableUrls));
		assertEquals(1, slots.size());
		assertEquals(imageUrl, slots.getFirst().url());
		assertFalse(slots.getFirst().loading());
		assertNotNull(slots.getFirst().preview());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-015")
	void loadsTheRegisteredScreenshotForCaptureAndShareChatMessages(@TempDir Path tempDir)
			throws IOException, InterruptedException {
		Path screenshot = tempDir.resolve("post-share-preview.png");
		assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", screenshot.toFile()));
		assertNotNull(ScreenshotShareState.registerShareableScreenshot(screenshot));

		ImagePreview preview = null;
		long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
		while (preview == null && System.nanoTime() < timeout) {
			List<ImagePreview> previews =
					ImagePreviews.find(List.of("Screenshot saved to post-share-preview.png"), 1);
			if (!previews.isEmpty()) {
				preview = previews.getFirst();
			} else {
				Thread.sleep(10);
			}
		}

		assertNotNull(preview);
		assertTrue(preview.url().startsWith("baseline-local-image:///"));
		assertTrue(preview.width() > 0);
		assertFalse(ImagePreviews.find(
				List.of("The view from spawn [Shared image: post-share-preview.png]"), 1).isEmpty());
	}
}
