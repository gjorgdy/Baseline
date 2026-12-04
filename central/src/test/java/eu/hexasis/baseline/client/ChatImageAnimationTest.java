package eu.hexasis.baseline.client;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Node;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.util.Iterator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatImageAnimationTest {
	@Test
	void decodesAnimatedGifFramesForChatPreviews() throws Exception {
		Method decode = Class.forName("eu.hexasis.baseline.client.ChatImageCache")
				.getDeclaredMethod("decodeAndResize", byte[].class);
		decode.setAccessible(true);
		ChatImageData image = (ChatImageData) decode.invoke(null, animatedGif());

		assertEquals(2, image.frameCount());
		assertNotEquals(java.util.Arrays.toString(image.framePngBytes(0)),
				java.util.Arrays.toString(image.framePngBytes(1)));
		assertTrue(image.frameDurationMillis(0) > 0);
		ChatImagePreview preview = new ChatImagePreview("https://example.com/animated.gif", image);
		assertEquals(0, preview.currentFrameIndex(0));
		assertEquals(1, preview.currentFrameIndex(preview.frameDurationMillis(0)));
	}

	private static byte[] animatedGif() throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("gif");
		ImageWriter writer = writers.next();
		try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
			writer.setOutput(output);
			writer.prepareWriteSequence(null);
			writeFrame(writer, Color.RED);
			writeFrame(writer, Color.BLUE);
			writer.endWriteSequence();
		} finally {
			writer.dispose();
		}
		return bytes.toByteArray();
	}

	private static void writeFrame(ImageWriter writer, Color color) throws Exception {
		BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < image.getWidth(); x++) {
			for (int y = 0; y < image.getHeight(); y++) {
				image.setRGB(x, y, color.getRGB());
			}
		}
		ImageTypeSpecifier type = ImageTypeSpecifier.createFromRenderedImage(image);
		ImageWriteParam parameters = writer.getDefaultWriteParam();
		IIOMetadata metadata = writer.getDefaultImageMetadata(type, parameters);
		String format = "javax_imageio_gif_image_1.0";
		IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
		IIOMetadataNode control = new IIOMetadataNode("GraphicControlExtension");
		control.setAttribute("disposalMethod", "doNotDispose");
		control.setAttribute("userInputFlag", "FALSE");
		control.setAttribute("transparentColorFlag", "FALSE");
		control.setAttribute("delayTime", "5");
		control.setAttribute("transparentColorIndex", "0");
		root.appendChild(control);
		metadata.setFromTree(format, root);
		writer.writeToSequence(new IIOImage(image, null, metadata), parameters);
	}

	private static IIOMetadataNode findNode(Node node, String name) {
		if (name.equals(node.getNodeName())) {
			return (IIOMetadataNode) node;
		}
		for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
			IIOMetadataNode found = findNode(child, name);
			if (found != null) {
				return found;
			}
		}
		throw new IllegalStateException("Missing GIF metadata node " + name);
	}
}
