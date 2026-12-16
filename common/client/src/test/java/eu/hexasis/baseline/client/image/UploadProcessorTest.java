package eu.hexasis.baseline.client.image;

import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.ImagePreviews;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UploadProcessorTest {
	@Test
	@Tag("TestID=VCS-UT-IMG-019")
	void preparesAwtClipboardAccessWhenMinecraftForcesHeadlessMode() {
		String originalHeadlessValue = System.getProperty("java.awt.headless");
		try {
			System.setProperty("java.awt.headless", "true");
			UploadProcessor.prepareAwtClipboardAccess();

			assertEquals("false", System.getProperty("java.awt.headless"));
		} finally {
			if (originalHeadlessValue == null) {
				System.clearProperty("java.awt.headless");
			} else {
				System.setProperty("java.awt.headless", originalHeadlessValue);
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-015")
	void capturesClipboardImageAsPng() throws IOException {
		BufferedImage image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_RGB);
		image.setRGB(1, 0, 0x00123456);
		Transferable contents = imageContents(image);

		byte[] imageBytes = UploadProcessor.captureClipboardImage(contents);
		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(imageBytes));

		assertEquals(2, decoded.getWidth());
		assertEquals(1, decoded.getHeight());
		assertEquals(0xFF123456, decoded.getRGB(1, 0));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-016")
	void rejectsClipboardContentsWithoutAnImage() {
		Transferable contents = new Transferable() {
			@Override
			public DataFlavor[] getTransferDataFlavors() {
				return new DataFlavor[0];
			}

			@Override
			public boolean isDataFlavorSupported(DataFlavor flavor) {
				return false;
			}

			@Override
			public Object getTransferData(DataFlavor flavor) throws IOException {
				throw new IOException("No image available");
			}
		};

		assertThrows(IOException.class, () -> UploadProcessor.captureClipboardImage(contents));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-024")
	void leavesTextOnlyClipboardContentsAvailableForChatPaste() {
		Transferable contents = new StringSelection("ordinary chat text");

		assertFalse(UploadProcessor.clipboardContainsImage(contents));
		assertThrows(IOException.class, () -> UploadProcessor.captureClipboardImage(contents));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-018")
	void capturesClipboardPngStreamFlavor() throws Exception {
		BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, 0x00123456);
		ByteArrayOutputStream encodedImage = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(image, "png", encodedImage));
		DataFlavor pngFlavor = new DataFlavor("image/png;class=java.io.InputStream");
		Transferable contents = new Transferable() {
			@Override
			public DataFlavor[] getTransferDataFlavors() {
				return new DataFlavor[]{pngFlavor};
			}

			@Override
			public boolean isDataFlavorSupported(DataFlavor flavor) {
				return pngFlavor.equals(flavor);
			}

			@Override
			public Object getTransferData(DataFlavor flavor) throws IOException {
				if (!isDataFlavorSupported(flavor)) {
					throw new IOException("Unsupported image flavor");
				}
				return new ByteArrayInputStream(encodedImage.toByteArray());
			}
		};

		assertTrue(UploadProcessor.clipboardContainsImage(contents));
		byte[] imageBytes = UploadProcessor.captureClipboardImage(contents);
		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(imageBytes));

		assertEquals(0xFF123456, decoded.getRGB(0, 0));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-017")
	void submitsTheCapturedClipboardImageInsteadOfReadingClipboardAgain() throws Exception {
		BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, 0x00654321);
		byte[] imageBytes = UploadProcessor.captureClipboardImage(imageContents(image));
		CountDownLatch uploadFinished = new CountDownLatch(1);
		AtomicReference<BaselineImageUploadChunk> sentChunk = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();

		assertTrue(UploadProcessor.submitClipboardImage(
				imageBytes, "Clipboard caption", chunk -> {
					sentChunk.set(chunk);
					uploadFinished.countDown();
				},
				exception -> {
					failure.set(exception);
					uploadFinished.countDown();
				}));
		assertTrue(uploadFinished.await(5, TimeUnit.SECONDS));

		assertNull(failure.get());
		assertTrue(sentChunk.get().fileName().startsWith("clipboard-"));
		assertTrue(sentChunk.get().fileName().endsWith(".png"));
		assertEquals("image/png", sentChunk.get().contentType());
		assertEquals("Clipboard caption", sentChunk.get().caption());
		assertArrayEquals(imageBytes, sentChunk.get().data());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-020")
	void makesUploadedClipboardImageAvailableToChatPreview() throws Exception {
		BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, 0x00654321);
		byte[] imageBytes = UploadProcessor.captureClipboardImage(imageContents(image));
		BaselineImageUploadChunk upload = submitClipboardImageAndAwait(imageBytes);

		ImagePreview preview = null;
		long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
		while (preview == null && System.nanoTime() < timeout) {
			List<ImagePreview> previews =
					ImagePreviews.find(List.of("Shared an image: " + upload.fileName()), 1);
			if (!previews.isEmpty()) {
				preview = previews.getFirst();
			} else {
				Thread.sleep(10);
			}
		}

		assertNotNull(preview);
		BufferedImage previewImage = ImageIO.read(new ByteArrayInputStream(preview.pngBytes()));
		assertEquals(0xFF654321, previewImage.getRGB(0, 0));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-021")
	void keepsEarlierClipboardImagePreviewWhenAnotherImageIsSent() throws Exception {
		BufferedImage firstImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		firstImage.setRGB(0, 0, 0x00123456);
		BufferedImage secondImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		secondImage.setRGB(0, 0, 0x00654321);

		BaselineImageUploadChunk firstUpload = submitClipboardImageAndAwait(
				UploadProcessor.captureClipboardImage(imageContents(firstImage)));
		BaselineImageUploadChunk secondUpload = submitClipboardImageAndAwait(
				UploadProcessor.captureClipboardImage(imageContents(secondImage)));

		assertNotEquals(firstUpload.fileName(), secondUpload.fileName());
		List<String> messages = List.of(
				"Shared an image: " + secondUpload.fileName(),
				"Shared an image: " + firstUpload.fileName());
		Map<String, Integer> expectedPixels = Map.of(
				firstUpload.fileName(), 0xFF123456,
				secondUpload.fileName(), 0xFF654321);
		List<ImagePreview> previews = List.of();
		long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
		while (previews.size() < 2 && System.nanoTime() < timeout) {
			previews = ImagePreviews.find(messages, 2);
			if (previews.size() < 2) {
				Thread.sleep(10);
			}
		}

		assertEquals(2, previews.size());
		for (ImagePreview preview : previews) {
			BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(preview.pngBytes()));
			assertEquals(expectedPixels.get(preview.fileName()), decoded.getRGB(0, 0));
		}
	}

	private static BaselineImageUploadChunk submitClipboardImageAndAwait(byte[] imageBytes) throws Exception {
		CountDownLatch uploadFinished = new CountDownLatch(1);
		AtomicReference<BaselineImageUploadChunk> sentChunk = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		assertTrue(UploadProcessor.submitClipboardImage(
				imageBytes, null, chunk -> {
					sentChunk.set(chunk);
					uploadFinished.countDown();
				}, exception -> {
					failure.set(exception);
					uploadFinished.countDown();
				}));
		assertTrue(uploadFinished.await(5, TimeUnit.SECONDS));
		assertNull(failure.get());
		return sentChunk.get();
	}

	private static Transferable imageContents(BufferedImage image) {
		return new Transferable() {
			@Override
			public DataFlavor[] getTransferDataFlavors() {
				return new DataFlavor[]{DataFlavor.imageFlavor};
			}

			@Override
			public boolean isDataFlavorSupported(DataFlavor flavor) {
				return DataFlavor.imageFlavor.equals(flavor);
			}

			@Override
			public Object getTransferData(DataFlavor flavor) throws IOException {
				if (!isDataFlavorSupported(flavor)) {
					throw new IOException("Unsupported image flavor");
				}
				return image;
			}
		};
	}
}