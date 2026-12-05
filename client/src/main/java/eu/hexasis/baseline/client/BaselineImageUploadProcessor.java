package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageOutputStream;
import java.awt.AWTError;
import java.awt.Graphics2D;
import java.awt.HeadlessException;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class BaselineImageUploadProcessor {
	private static final long MAX_IMAGE_PIXELS = 16_000_000L;
	private static final System.Logger LOGGER = System.getLogger(BaselineImageUploadProcessor.class.getName());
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
			return clipboardContainsImage(getSystemClipboardContents());
		} catch (AWTError | HeadlessException | IllegalStateException | SecurityException exception) {
			return false;
		}
	}

	static void prepareAwtClipboardAccess() {
		System.setProperty("java.awt.headless", "false");
	}

	private static Transferable getSystemClipboardContents() {
		prepareAwtClipboardAccess();
		return Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
	}

	static boolean clipboardContainsImage(Transferable contents) {
		if (contents == null) {
			return false;
		}
		for (DataFlavor flavor : contents.getTransferDataFlavors()) {
			if (isImageFlavor(flavor)) {
				return true;
			}
		}
		return false;
	}

	public static byte[] captureClipboardImage() throws IOException {
		try {
			return captureClipboardImage(getSystemClipboardContents());
		} catch (AWTError | HeadlessException | IllegalStateException | SecurityException exception) {
			throw new IOException("The system clipboard image could not be read", exception);
		}
	}

	static byte[] captureClipboardImage(Transferable contents) throws IOException {
		if (!clipboardContainsImage(contents)) {
			throw new IOException("The system clipboard no longer contains an image");
		}
		IOException lastFailure = null;
		for (DataFlavor flavor : contents.getTransferDataFlavors()) {
			if (!isImageFlavor(flavor)) {
				continue;
			}
			try {
				return encodeClipboardImage(contents.getTransferData(flavor));
			} catch (UnsupportedFlavorException exception) {
				lastFailure = new IOException("The system clipboard image format is not supported", exception);
			} catch (IOException exception) {
				lastFailure = exception;
			}
		}
		throw new IOException("The system clipboard image format is not supported", lastFailure);
	}

	private static boolean isImageFlavor(DataFlavor flavor) {
		return DataFlavor.imageFlavor.equals(flavor) || "image".equalsIgnoreCase(flavor.getPrimaryType());
	}

	private static byte[] encodeClipboardImage(Object imageData) throws IOException {
		if (imageData instanceof Image image) {
			return encodeClipboardImage(image);
		}
		if (imageData instanceof InputStream imageStream) {
			try (imageStream) {
				return encodeClipboardImage(imageStream);
			}
		}
		if (imageData instanceof byte[] imageBytes) {
			try (ByteArrayInputStream imageStream = new ByteArrayInputStream(imageBytes)) {
				return encodeClipboardImage(imageStream);
			}
		}
		throw new IOException("The system clipboard image format is not supported");
	}

	private static byte[] encodeClipboardImage(InputStream imageStream) throws IOException {
		BufferedImage image = ImageIO.read(imageStream);
		if (image == null) {
			throw new IOException("The system clipboard image could not be decoded");
		}
		return encodeClipboardImage(image);
	}

	public static boolean submitScreenshot(
			Path screenshot,
			String caption,
			Consumer<BaselineImageUploadChunk> chunkSender,
			Consumer<Throwable> failureHandler) {
		return submit(() -> readScreenshot(screenshot, caption), chunkSender, failureHandler);
	}

	public static boolean submitClipboardImage(
			byte[] imageBytes,
			String caption,
			Consumer<BaselineImageUploadChunk> chunkSender,
			Consumer<Throwable> failureHandler) {
		byte[] imageSnapshot = imageBytes.clone();
		return submit(() -> createClipboardUploadChunks(imageSnapshot, caption), chunkSender, failureHandler);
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

	private static List<BaselineImageUploadChunk> createClipboardUploadChunks(byte[] imageBytes, String caption)
			throws IOException {
		if (imageBytes.length < 1 || imageBytes.length > BaselineProtocol.MAX_IMAGE_UPLOAD_BYTES) {
			throw new IOException("Clipboard image exceeds the image upload size limit");
		}
		UUID imageId = UUID.randomUUID();
		String fileName = ScreenshotShareState.clipboardImageFileName(imageId);
		try {
			ScreenshotShareState.registerShareableClipboardImage(imageId, imageBytes);
		} catch (IOException exception) {
			LOGGER.log(System.Logger.Level.WARNING,
					"Could not make the clipboard image available for a local chat preview.", exception);
		}
		return BaselineImageUploadChunker.split(fileName, "image/png", caption, imageBytes);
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