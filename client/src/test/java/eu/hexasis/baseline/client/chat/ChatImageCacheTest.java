package eu.hexasis.baseline.client.chat;

import org.jcodec.api.awt.AWTSequenceEncoder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChatImageCacheTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-MVW-006")
	void retriesMediaDownloadUntilTheThirdAttemptSucceeds() throws Exception {
		AtomicInteger attempts = new AtomicInteger();
		ChatImageData expected = new ChatImageData(1, 1, new byte[]{1});

		ChatImageData actual = ChatImageCache.retryDownload(() -> {
			if (attempts.incrementAndGet() < 3) {
				throw new IOException("Temporary download failure.");
			}
			return expected;
		});

		assertSame(expected, actual);
		assertEquals(3, attempts.get());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-007")
	void stopsMediaDownloadAfterThreeFailedAttempts() {
		AtomicInteger attempts = new AtomicInteger();

		assertThrows(IOException.class, () -> ChatImageCache.retryDownload(() -> {
			attempts.incrementAndGet();
			throw new IOException("Download failure.");
		}));

		assertEquals(3, attempts.get());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-011")
	void retainsOnlyTheFiftyMostRecentlyUsedMediaEntries() {
		String keyPrefix = "https://example.com/session-cache/" + UUID.randomUUID() + "/";
		for (int index = 0; index < 50; index++) {
			ChatImageCache.cacheImage(keyPrefix + index, new ChatImageData(1, 1, new byte[]{1}));
		}

		ChatImageCache.get(keyPrefix + "0");
		ChatImageCache.cacheImage(keyPrefix + "50", new ChatImageData(1, 1, new byte[]{1}));

		assertNotNull(ChatImageCache.get(keyPrefix + "0"));
		assertNull(ChatImageCache.get(keyPrefix + "1"));
		assertNotNull(ChatImageCache.get(keyPrefix + "50"));
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-003")
	void preservesOriginalImageResolutionForTheViewer() throws Exception {
		BufferedImage source = new BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = source.createGraphics();
		try {
			graphics.setColor(Color.GREEN);
			graphics.fillRect(0, 0, source.getWidth(), source.getHeight());
		} finally {
			graphics.dispose();
		}
		ByteArrayOutputStream encoded = new ByteArrayOutputStream();
		ImageIO.write(source, "png", encoded);

		ChatImageData image = ChatImageCache.decodeImage(encoded.toByteArray());
		BufferedImage thumbnail = ImageIO.read(new ByteArrayInputStream(image.pngBytes()));
		BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(image.sourceFramePngBytes(0)));

		assertEquals(512, image.width());
		assertEquals(384, image.height());
		assertEquals(1200, image.sourceWidth());
		assertEquals(900, image.sourceHeight());
		assertEquals(512, thumbnail.getWidth());
		assertEquals(384, thumbnail.getHeight());
		assertEquals(1200, decoded.getWidth());
		assertEquals(900, decoded.getHeight());
		assertEquals(Color.GREEN.getRGB(), decoded.getRGB(1199, 899));
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-004")
	void preservesOriginalVideoFrameResolution() throws Exception {
		Path video = temporaryDirectory.resolve("preview.mp4");
		AWTSequenceEncoder encoder = AWTSequenceEncoder.create25Fps(video.toFile());
		try {
			for (int index = 0; index < 6; index++) {
				BufferedImage frame = new BufferedImage(640, 480, BufferedImage.TYPE_3BYTE_BGR);
				Graphics2D graphics = frame.createGraphics();
				try {
					graphics.setColor(index % 2 == 0 ? Color.RED : Color.BLUE);
					graphics.fillRect(0, 0, frame.getWidth(), frame.getHeight());
				} finally {
					graphics.dispose();
				}
				encoder.encodeImage(frame);
			}
		} finally {
			encoder.finish();
		}

		ChatImageData preview = ChatImageCache.decodeMp4(Files.readAllBytes(video));
		BufferedImage fullFrame = ImageIO.read(new ByteArrayInputStream(preview.sourceFramePngBytes(0)));

		assertEquals(512, preview.width());
		assertEquals(384, preview.height());
		assertEquals(640, preview.sourceWidth());
		assertEquals(480, preview.sourceHeight());
		assertEquals(6, preview.frameCount());
		assertNotNull(ImageIO.read(new ByteArrayInputStream(preview.framePngBytes(0))));
		assertEquals(640, fullFrame.getWidth());
		assertEquals(480, fullFrame.getHeight());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-005")
	void preservesOriginalGifFrameResolution() throws Exception {
		ByteArrayOutputStream encoded = new ByteArrayOutputStream();
		Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("gif");
		ImageWriter writer = writers.next();
		try (ImageOutputStream output = ImageIO.createImageOutputStream(encoded)) {
			writer.setOutput(output);
			writer.prepareWriteSequence(null);
			for (int index = 0; index < 2; index++) {
				BufferedImage frame = new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB);
				Graphics2D graphics = frame.createGraphics();
				try {
					graphics.setColor(index == 0 ? Color.RED : Color.BLUE);
					graphics.fillRect(0, 0, frame.getWidth(), frame.getHeight());
				} finally {
					graphics.dispose();
				}
				writer.writeToSequence(new IIOImage(frame, null, null), writer.getDefaultWriteParam());
			}
			writer.endWriteSequence();
		} finally {
			writer.dispose();
		}

		ChatImageData image = ChatImageCache.decodeImage(encoded.toByteArray());
		BufferedImage fullFrame = ImageIO.read(new ByteArrayInputStream(image.sourceFramePngBytes(0)));

		assertEquals(512, image.width());
		assertEquals(341, image.height());
		assertEquals(600, image.sourceWidth());
		assertEquals(400, image.sourceHeight());
		assertEquals(2, image.frameCount());
		assertEquals(600, fullFrame.getWidth());
		assertEquals(400, fullFrame.getHeight());
	}
}
