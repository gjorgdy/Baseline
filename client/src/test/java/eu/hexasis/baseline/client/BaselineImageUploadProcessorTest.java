package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineImageUploadProcessorTest {
	@Test
	@Tag("TestID=VCS-UT-IMG-019")
	void preparesAwtClipboardAccessWhenMinecraftForcesHeadlessMode() {
		String originalHeadlessValue = System.getProperty("java.awt.headless");
		try {
			System.setProperty("java.awt.headless", "true");
			BaselineImageUploadProcessor.prepareAwtClipboardAccess();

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

		byte[] imageBytes = BaselineImageUploadProcessor.captureClipboardImage(contents);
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

		assertThrows(IOException.class, () -> BaselineImageUploadProcessor.captureClipboardImage(contents));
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

		assertTrue(BaselineImageUploadProcessor.clipboardContainsImage(contents));
		byte[] imageBytes = BaselineImageUploadProcessor.captureClipboardImage(contents);
		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(imageBytes));

		assertEquals(0xFF123456, decoded.getRGB(0, 0));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-017")
	void submitsTheCapturedClipboardImageInsteadOfReadingClipboardAgain() throws Exception {
		BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, 0x00654321);
		byte[] imageBytes = BaselineImageUploadProcessor.captureClipboardImage(imageContents(image));
		CountDownLatch uploadFinished = new CountDownLatch(1);
		AtomicReference<BaselineImageUploadChunk> sentChunk = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();

		assertTrue(BaselineImageUploadProcessor.submitClipboardImage(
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
		assertEquals("clipboard.png", sentChunk.get().fileName());
		assertEquals("image/png", sentChunk.get().contentType());
		assertEquals("Clipboard caption", sentChunk.get().caption());
		assertArrayEquals(imageBytes, sentChunk.get().data());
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