package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.HeadlessException;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class BaselineImageUploadProcessor {
	private static final long MAX_IMAGE_PIXELS = 16_000_000L;
	private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(
			1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1), runnable -> {
				Thread thread = new Thread(runnable, "baseline-image-processor");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());

	private BaselineImageUploadProcessor() {
	}

	public static boolean clipboardContainsImage() {
		try {
			return Toolkit.getDefaultToolkit().getSystemClipboard().isDataFlavorAvailable(DataFlavor.imageFlavor);
		} catch (HeadlessException | IllegalStateException | SecurityException exception) {
			return false;
		}
	}

	public static boolean submitScreenshot(
			Path screenshot,
			String caption,
			Consumer<BaselineImageUploadChunk> chunkSender,
			Consumer<Throwable> failureHandler) {
		return submit(() -> readScreenshot(screenshot, caption), chunkSender, failureHandler);
	}

	public static boolean submitClipboardImage(
			String caption,
			Consumer<BaselineImageUploadChunk> chunkSender,
			Consumer<Throwable> failureHandler) {
		return submit(() -> readClipboardImage(caption), chunkSender, failureHandler);
	}

	private static boolean submit(
			Callable<List<BaselineImageUploadChunk>> uploadPreparation,
			Consumer<BaselineImageUploadChunk> chunkSender,
			Consumer<Throwable> failureHandler) {
		try {
			EXECUTOR.execute(() -> {
				try {
					for (BaselineImageUploadChunk chunk : uploadPreparation.call()) {
						chunkSender.accept(chunk);
					}
				} catch (Exception exception) {
					failureHandler.accept(exception);
				}
			});
			return true;
		} catch (RejectedExecutionException exception) {
			return false;
		}
	}

	private static List<BaselineImageUploadChunk> readScreenshot(Path screenshot, String caption) throws IOException {
		if (screenshot == null || !Files.isRegularFile(screenshot)) {
			throw new IOException("The captured screenshot is no longer available");
		}
		long fileLength = Files.size(screenshot);
		if (fileLength < 1 || fileLength > BaselineProtocol.MAX_IMAGE_UPLOAD_BYTES) {
			throw new IOException("Screenshot exceeds the image upload size limit");
		}
		byte[] imageBytes = Files.readAllBytes(screenshot);
		return BaselineImageUploadChunker.split(screenshot.getFileName().toString(), "image/png", caption, imageBytes);
	}

	private static List<BaselineImageUploadChunk> readClipboardImage(String caption) throws Exception {
		Transferable contents = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
		if (contents == null || !contents.isDataFlavorSupported(DataFlavor.imageFlavor)) {
			throw new IOException("The system clipboard no longer contains an image");
		}
		Object imageData = contents.getTransferData(DataFlavor.imageFlavor);
		if (!(imageData instanceof Image image)) {
			throw new IOException("The system clipboard image format is not supported");
		}
		byte[] imageBytes = encodeClipboardImage(image);
		return BaselineImageUploadChunker.split("clipboard.png", "image/png", caption, imageBytes);
	}

	private static byte[] encodeClipboardImage(Image image) throws IOException {
		int width = image.getWidth(null);
		int height = image.getHeight(null);
		if (width < 1 || height < 1 || (long) width * height > MAX_IMAGE_PIXELS) {
			throw new IOException("Clipboard image dimensions exceed the supported limit");
		}
		BufferedImage bufferedImage;
		if (image instanceof BufferedImage source) {
			bufferedImage = source;
		} else {
			bufferedImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = bufferedImage.createGraphics();
			try {
				graphics.drawImage(image, 0, 0, null);
			} finally {
				graphics.dispose();
			}
		}

		ByteArrayOutputStream imageBytes = new ByteArrayOutputStream();
		OutputStream limitedOutput = new OutputStream() {
			@Override
			public void write(int value) throws IOException {
				ensureCapacity(1);
				imageBytes.write(value);
			}

			@Override
			public void write(byte[] bytes, int offset, int length) throws IOException {
				ensureCapacity(length);
				imageBytes.write(bytes, offset, length);
			}

			private void ensureCapacity(int additionalBytes) throws IOException {
				if (additionalBytes < 0 || (long) imageBytes.size() + additionalBytes > BaselineProtocol.MAX_IMAGE_UPLOAD_BYTES) {
					throw new IOException("Clipboard image exceeds the image upload size limit");
				}
			}
		};
		try (ImageOutputStream imageOutput = ImageIO.createImageOutputStream(limitedOutput)) {
			if (imageOutput == null || !ImageIO.write(bufferedImage, "png", imageOutput)) {
				throw new IOException("Clipboard image could not be encoded as PNG");
			}
			imageOutput.flush();
		}
		return imageBytes.toByteArray();
	}
}