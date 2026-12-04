package eu.hexasis.baseline.client;

import org.jcodec.api.awt.AWTSequenceEncoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ChatImageCacheTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	void decodesMp4IntoAnimatedPreviewFrames() throws Exception {
		Path video = temporaryDirectory.resolve("preview.mp4");
		AWTSequenceEncoder encoder = AWTSequenceEncoder.create25Fps(video.toFile());
		try {
			for (int index = 0; index < 6; index++) {
				BufferedImage frame = new BufferedImage(32, 32, BufferedImage.TYPE_3BYTE_BGR);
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

		assertEquals(32, preview.width());
		assertEquals(32, preview.height());
		assertEquals(6, preview.frameCount());
		assertNotNull(ImageIO.read(new ByteArrayInputStream(preview.framePngBytes(0))));
	}
}
