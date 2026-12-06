package eu.hexasis.baseline.client.chat;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.metadata.IIOMetadataNode;
import org.w3c.dom.Node;
import java.awt.Graphics2D;
import java.awt.AlphaComposite;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.nio.ByteBuffer;
import org.jcodec.api.FrameGrab;
import org.jcodec.api.JCodecException;
import org.jcodec.common.DemuxerTrackMeta;
import org.jcodec.common.io.ByteBufferSeekableByteChannel;
import org.jcodec.common.model.Picture;
import org.jcodec.common.model.Size;
import org.jcodec.scale.AWTUtil;

final class ChatImageCache {
	private static final System.Logger LOGGER = System.getLogger(ChatImageCache.class.getName());
	private static final int MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024;
	private static final int MAX_SOURCE_DIMENSION = 4096;
	private static final long MAX_SOURCE_PIXELS = 8_000_000L;
	private static final int MAX_ANIMATION_FRAMES = 24;
	private static final long MAX_ANIMATION_PIXELS = 16_000_000L;
	private static final int MAX_PREVIEW_WIDTH = 512;
	private static final int MAX_PREVIEW_HEIGHT = 384;
	private static final int MAX_CACHE_ENTRIES = 50;
	private static final int MAX_CACHE_BYTES = 64 * 1024 * 1024;
	private static final int MAX_REDIRECTS = 3;
	private static final int MAX_DOWNLOAD_ATTEMPTS = 3;
	private static final int DOWNLOAD_THREAD_COUNT = 4;
	private static final ChatSessionLruCache<String, ChatImageData> IMAGES =
			new ChatSessionLruCache<>(MAX_CACHE_ENTRIES);
	private static final Set<String> FAILURES = new java.util.LinkedHashSet<>();
	private static final Set<String> PENDING = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static final ThreadPoolExecutor DOWNLOADS = new ThreadPoolExecutor(
			DOWNLOAD_THREAD_COUNT, DOWNLOAD_THREAD_COUNT, 0L, TimeUnit.MILLISECONDS,
			new ArrayBlockingQueue<>(128),
			new ChatImageDownloadThreadFactory(), new ThreadPoolExecutor.AbortPolicy());
	private static int cachedBytes;

	private ChatImageCache() {
	}

	static ChatImageData get(String url) {
		synchronized (IMAGES) {
			return IMAGES.get(url);
		}
	}

	static boolean contains(String url) {
		synchronized (IMAGES) {
			return IMAGES.containsKey(url);
		}
	}

	static boolean hasFailed(String url) {
		synchronized (IMAGES) {
			return FAILURES.contains(url);
		}
	}

	static boolean isPending(String url) {
		return PENDING.contains(url);
	}

	static void request(String url) {
		synchronized (IMAGES) {
			if (IMAGES.containsKey(url) || PENDING.contains(url)) {
				return;
			}
			if (FAILURES.contains(url)) {
				return;
			}
			PENDING.add(url);
		}
		try {
			DOWNLOADS.execute(() -> {
				try {
					ChatImageData image = downloadWithRetries(url);
					cacheImage(url, image);
				} catch (IOException exception) {
					markFailed(url);
				} finally {
					PENDING.remove(url);
				}
			});
		} catch (java.util.concurrent.RejectedExecutionException exception) {
			PENDING.remove(url);
			markFailed(url);
		}
	}

	static void requestLocal(String cacheKey, Path imagePath) {
		synchronized (IMAGES) {
			if (IMAGES.containsKey(cacheKey) || PENDING.contains(cacheKey) || FAILURES.contains(cacheKey)) {
				return;
			}
			PENDING.add(cacheKey);
		}
		try {
			DOWNLOADS.execute(() -> {
				try (InputStream input = Files.newInputStream(imagePath)) {
					ChatImageData image = decodeImage(readLimited(input));
					cacheImage(cacheKey, image);
				} catch (IOException exception) {
					markFailed(cacheKey);
				} finally {
					PENDING.remove(cacheKey);
				}
			});
		} catch (java.util.concurrent.RejectedExecutionException exception) {
			PENDING.remove(cacheKey);
			markFailed(cacheKey);
		}
	}

	static void cacheImage(String key, ChatImageData image) {
		synchronized (IMAGES) {
			ChatImageData previous = IMAGES.remove(key);
			if (previous != null) {
				cachedBytes -= previous.encodedSize();
			}
			cachedBytes += image.encodedSize();
			for (ChatImageData evicted : IMAGES.put(key, image)) {
				cachedBytes -= evicted.encodedSize();
			}
			evictOldImages();
		}
	}

	private static ChatImageData downloadWithRetries(String url) throws IOException {
		return retryDownload(() -> download(url));
	}

	static <T> T retryDownload(java.util.concurrent.Callable<T> downloadOperation) throws IOException {
		IOException lastFailure = null;
		for (int attempt = 1; attempt <= MAX_DOWNLOAD_ATTEMPTS; attempt++) {
			try {
				T result = downloadOperation.call();
				if (result != null) {
					return result;
				}
				lastFailure = new IOException("Media URL did not return supported image or video content.");
			} catch (Exception exception) {
				if (exception instanceof InterruptedException) {
					Thread.currentThread().interrupt();
				}
				lastFailure = exception instanceof IOException ioException
						? ioException : new IOException("Could not load chat media.", exception);
			}
		}
		LOGGER.log(System.Logger.Level.WARNING, "Could not load chat media after "
				+ MAX_DOWNLOAD_ATTEMPTS + " attempts.", lastFailure);
		throw lastFailure;
	}

	private static void markFailed(String url) {
		synchronized (IMAGES) {
			FAILURES.add(url);
			while (FAILURES.size() > 256) {
				FAILURES.remove(FAILURES.iterator().next());
			}
		}
	}

	private static ChatImageData download(String value) throws IOException {
		URI uri;
		try {
			uri = URI.create(value);
		} catch (IllegalArgumentException exception) {
			throw new IOException("Invalid image URL.", exception);
		}
		byte[] body = null;
		for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
			validateRemoteUri(uri);
			URLConnection connection = uri.toURL().openConnection();
			if (!(connection instanceof HttpURLConnection http)) {
				throw new IOException("Unsupported image URL protocol.");
			}
			http.setInstanceFollowRedirects(false);
			http.setUseCaches(false);
			http.setConnectTimeout(8_000);
			http.setReadTimeout(8_000);
			http.setRequestProperty("User-Agent",
					"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
							+ "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
			http.setRequestProperty("Accept", "image/*,*/*;q=0.8");
			try {
				int status = http.getResponseCode();
				if (status >= 300 && status < 400) {
					String location = http.getHeaderField("Location");
					if (location == null || redirect == MAX_REDIRECTS) {
						throw new IOException("Media URL redirected too many times.");
					}
					uri = uri.resolve(location);
					continue;
				}
				if (status < 200 || status >= 300) {
					if (status == HttpURLConnection.HTTP_NOT_FOUND && isDiscordMediaHost(uri.getHost())) {
						throw new IOException("Discord reports this attachment is no longer available. "
								+ "It may have been deleted or its signed URL expired; copy a fresh image URL "
								+ "and keep its query parameters. Requested " + safeRequestTarget(uri) + ".");
					}
					throw new IOException("Image server returned HTTP " + status + " for "
							+ safeRequestTarget(uri) + ".");
				}
				String contentType = http.getContentType();
				if (contentType == null) {
					return null;
				}
				contentType = contentType.toLowerCase(java.util.Locale.ROOT);
				boolean video = contentType.startsWith("video/mp4");
				if (video && (isKlipyHost(uri.getHost()) || isDiscordProxyVideo(uri))) {
					throw new IOException("This video source requires an approved direct-delivery method.");
				}
				if (!video && !contentType.startsWith("image/")) {
					return null;
				}
				int contentLength = http.getContentLength();
				if (contentLength > MAX_DOWNLOAD_BYTES) {
					throw new IOException("Chat media exceeds the download size limit.");
				}
				try (InputStream input = http.getInputStream()) {
					body = readLimited(input);
				}
				if (video) {
					return decodeMp4(body);
				}
				break;
			} finally {
				http.disconnect();
			}
		}
		if (body == null) {
			throw new IOException("Image download did not return content.");
		}
		return decodeImage(body);
	}

	private static String safeRequestTarget(URI uri) {
		String path = uri.getRawPath();
		return uri.getHost() + (path == null || path.isEmpty() ? "/" : path);
	}

	private static boolean isDiscordMediaHost(String host) {
		return "media.discordapp.net".equalsIgnoreCase(host)
				|| "cdn.discordapp.com".equalsIgnoreCase(host);
	}

	private static boolean isKlipyHost(String host) {
		return host != null && ("klipy.com".equalsIgnoreCase(host)
				|| host.toLowerCase(java.util.Locale.ROOT).endsWith(".klipy.com"));
	}

	private static boolean isDiscordProxyVideo(URI uri) {
		String path = uri.getRawPath();
		return "media.discordapp.net".equalsIgnoreCase(uri.getHost())
				&& path != null && path.startsWith("/external/");
	}

	static void validateRemoteUri(URI uri) throws IOException {
		String scheme = uri.getScheme();
		String host = uri.getHost();
		if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
				|| host == null || uri.getUserInfo() != null) {
			throw new IOException("Only public HTTP(S) media URLs are supported.");
		}
		for (InetAddress address : InetAddress.getAllByName(host)) {
			if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
					|| address.isSiteLocalAddress() || address.isMulticastAddress() || isUniqueLocal(address)) {
				throw new IOException("Private network image URLs are not supported.");
			}
		}
	}

	private static boolean isUniqueLocal(InetAddress address) {
		byte[] bytes = address.getAddress();
		return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
	}

	private static byte[] readLimited(InputStream input) throws IOException {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		int total = 0;
		int count;
		while ((count = input.read(buffer)) != -1) {
			total += count;
			if (total > MAX_DOWNLOAD_BYTES) {
				throw new IOException("Chat media exceeds the download size limit.");
			}
			output.write(buffer, 0, count);
		}
		return output.toByteArray();
	}

	static ChatImageData decodeImage(byte[] bytes) throws IOException {
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
			if (input == null) {
				throw new IOException("Could not read the image.");
			}

			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new IOException("Unsupported image format.");
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(input, false, false);
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				if (width < 1 || height < 1 || width > MAX_SOURCE_DIMENSION || height > MAX_SOURCE_DIMENSION
						|| (long) width * height > MAX_SOURCE_PIXELS) {
					throw new IOException("Image dimensions exceed the supported limit.");
				}
				if ("gif".equalsIgnoreCase(reader.getFormatName())) {
					return decodeGif(reader);
				}
				BufferedImage decoded = reader.read(0);
				if (decoded == null) {
					throw new IOException("Could not decode the image.");
				}
				return toPng(decoded);
			} finally {
				reader.dispose();
			}
		}
	}

	static ChatImageData decodeMp4(byte[] bytes) throws IOException {
		try (ByteBufferSeekableByteChannel channel =
					 ByteBufferSeekableByteChannel.readFromByteBuffer(ByteBuffer.wrap(bytes))) {
			FrameGrab grab = FrameGrab.createFrameGrab(channel);
			DemuxerTrackMeta metadata = grab.getVideoTrack().getMeta();
			Size size = metadata.getVideoCodecMeta().getSize();
			if (size == null || size.getWidth() < 1 || size.getHeight() < 1
					|| size.getWidth() > MAX_SOURCE_DIMENSION || size.getHeight() > MAX_SOURCE_DIMENSION
					|| (long) size.getWidth() * size.getHeight() > MAX_SOURCE_PIXELS) {
				throw new IOException("Video dimensions exceed the preview limit.");
			}
			int totalFrames = metadata.getTotalFrames();
			if (totalFrames < 1) {
				throw new IOException("Video has no decodable frames.");
			}
			int frameCount = animationFrameCount(totalFrames, size.getWidth(), size.getHeight());
			double totalDuration = metadata.getTotalDuration();
			int frameDuration = Double.isFinite(totalDuration) && totalDuration > 0
					? (int) Math.max(40, Math.min(1000, Math.round(totalDuration * 1000 / frameCount)))
					: 100;
			List<ChatImageData.Frame> frames = new ArrayList<>(frameCount);
			List<ChatImageData.Frame> sourceFrames = new ArrayList<>(frameCount);
			int width = 0;
			int height = 0;
			for (int index = 0; index < frameCount; index++) {
				int frameNumber = frameCount == 1
						? 0 : (int) Math.round((double) index * (totalFrames - 1) / (frameCount - 1));
				Picture picture = grab.seekToFramePrecise(frameNumber).getNativeFrame();
				if (picture == null) {
					continue;
				}
				BufferedImage decoded = AWTUtil.toBufferedImage(picture);
				if (width == 0) {
					width = decoded.getWidth();
					height = decoded.getHeight();
				}
				sourceFrames.add(toPngFrame(decoded, frameDuration));
				frames.add(toPreviewPngFrame(decoded, frameDuration));
			}
			if (frames.isEmpty()) {
				throw new IOException("Video has no decodable frames.");
			}
			return new ChatImageData(previewWidth(width, height), previewHeight(width, height), frames,
					width, height, sourceFrames);
		} catch (JCodecException exception) {
			throw new IOException("Could not decode the MP4 preview.", exception);
		}
	}

	private static ChatImageData decodeGif(ImageReader reader) throws IOException {
		int totalFrameCount = reader.getNumImages(true);
		int canvasWidth = reader.getWidth(0);
		int canvasHeight = reader.getHeight(0);
		IIOMetadata streamMetadata = reader.getStreamMetadata();
		if (streamMetadata != null) {
			IIOMetadataNode logicalScreen = findNode(
					streamMetadata.getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
			if (logicalScreen != null) {
				canvasWidth = integerAttribute(logicalScreen, "logicalScreenWidth", canvasWidth);
				canvasHeight = integerAttribute(logicalScreen, "logicalScreenHeight", canvasHeight);
			}
		}
		if (canvasWidth < 1 || canvasHeight < 1 || canvasWidth > MAX_SOURCE_DIMENSION
				|| canvasHeight > MAX_SOURCE_DIMENSION
				|| (long) canvasWidth * canvasHeight > MAX_SOURCE_PIXELS) {
			throw new IOException("GIF dimensions exceed the supported limit.");
		}
		int frameCount = animationFrameCount(totalFrameCount, canvasWidth, canvasHeight);

		BufferedImage canvas = new BufferedImage(canvasWidth, canvasHeight, BufferedImage.TYPE_INT_ARGB);
		List<ChatImageData.Frame> frames = new ArrayList<>(frameCount);
		List<ChatImageData.Frame> sourceFrames = new ArrayList<>(frameCount);
		IIOMetadataNode previousControl = null;
		BufferedImage previousCanvas = null;
		int previousLeft = 0;
		int previousTop = 0;
		int previousWidth = 0;
		int previousHeight = 0;
		for (int index = 0; index < frameCount; index++) {
			if (previousControl != null) {
				String disposal = previousControl.getAttribute("disposalMethod");
				if ("restoreToBackgroundColor".equals(disposal)) {
					Graphics2D graphics = canvas.createGraphics();
					try {
						graphics.setComposite(AlphaComposite.Clear);
						graphics.fillRect(previousLeft, previousTop, previousWidth, previousHeight);
					} finally {
						graphics.dispose();
					}
				} else if ("restoreToPrevious".equals(disposal) && previousCanvas != null) {
					canvas = previousCanvas;
				}
			}

			IIOMetadata metadata = reader.getImageMetadata(index);
			IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree("javax_imageio_gif_image_1.0");
			IIOMetadataNode descriptor = findNode(root, "ImageDescriptor");
			IIOMetadataNode control = findNode(root, "GraphicControlExtension");
			int left = integerAttribute(descriptor, "imageLeftPosition", 0);
			int top = integerAttribute(descriptor, "imageTopPosition", 0);
			BufferedImage previous = "restoreToPrevious".equals(control == null
					? "" : control.getAttribute("disposalMethod")) ? copyImage(canvas) : null;
			BufferedImage frame = reader.read(index);
			if (frame == null) {
				throw new IOException("Could not decode GIF frame.");
			}
			Graphics2D graphics = canvas.createGraphics();
			try {
				graphics.setComposite(AlphaComposite.SrcOver);
				graphics.drawImage(frame, left, top, null);
			} finally {
				graphics.dispose();
			}
			int delay = control == null ? 10 : integerAttribute(control, "delayTime", 10);
			int durationMillis = Math.max(2, delay) * 10;
			sourceFrames.add(toPngFrame(canvas, durationMillis));
			frames.add(toPreviewPngFrame(canvas, durationMillis));

			previousControl = control;
			previousCanvas = previous;
			previousLeft = left;
			previousTop = top;
			previousWidth = frame.getWidth();
			previousHeight = frame.getHeight();
		}
		if (frames.isEmpty()) {
			throw new IOException("GIF has no decodable frames.");
		}
		return new ChatImageData(previewWidth(canvasWidth, canvasHeight), previewHeight(canvasWidth, canvasHeight),
				frames, canvasWidth, canvasHeight, sourceFrames);
	}

	private static ChatImageData.Frame toPngFrame(BufferedImage source, int durationMillis) throws IOException {
		return new ChatImageData.Frame(encodePng(source), durationMillis);
	}

	private static ChatImageData.Frame toPreviewPngFrame(BufferedImage source, int durationMillis) throws IOException {
		return new ChatImageData.Frame(encodePng(resizeForPreview(source)), durationMillis);
	}

	private static BufferedImage resizeForPreview(BufferedImage source) {
		int width = previewWidth(source.getWidth(), source.getHeight());
		int height = previewHeight(source.getWidth(), source.getHeight());
		if (width == source.getWidth() && height == source.getHeight()) {
			return source;
		}
		BufferedImage resized = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = resized.createGraphics();
		try {
			graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			graphics.drawImage(source, 0, 0, width, height, null);
		} finally {
			graphics.dispose();
		}
		return resized;
	}

	private static int previewWidth(int sourceWidth, int sourceHeight) {
		return Math.max(1, (int) Math.round(sourceWidth * previewScale(sourceWidth, sourceHeight)));
	}

	private static int previewHeight(int sourceWidth, int sourceHeight) {
		return Math.max(1, (int) Math.round(sourceHeight * previewScale(sourceWidth, sourceHeight)));
	}

	private static double previewScale(int sourceWidth, int sourceHeight) {
		return Math.min(1.0, Math.min((double) MAX_PREVIEW_WIDTH / sourceWidth,
				(double) MAX_PREVIEW_HEIGHT / sourceHeight));
	}

	private static int animationFrameCount(int availableFrames, int width, int height) {
		int pixelBudgetFrameCount = (int) Math.max(1, MAX_ANIMATION_PIXELS / ((long) width * height));
		return Math.min(availableFrames, Math.min(MAX_ANIMATION_FRAMES, pixelBudgetFrameCount));
	}

	private static BufferedImage copyImage(BufferedImage source) {
		BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = copy.createGraphics();
		try {
			graphics.drawImage(source, 0, 0, null);
		} finally {
			graphics.dispose();
		}
		return copy;
	}

	private static IIOMetadataNode findNode(Node root, String name) {
		if (root == null) {
			return null;
		}
		if (name.equals(root.getNodeName())) {
			return (IIOMetadataNode) root;
		}
		for (Node child = root.getFirstChild(); child != null; child = child.getNextSibling()) {
			IIOMetadataNode found = findNode(child, name);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private static int integerAttribute(IIOMetadataNode node, String name, int fallback) {
		if (node == null) {
			return fallback;
		}
		try {
			return Integer.parseInt(node.getAttribute(name));
		} catch (NumberFormatException exception) {
			return fallback;
		}
	}

	private static ChatImageData toPng(BufferedImage source) throws IOException {
		int previewWidth = previewWidth(source.getWidth(), source.getHeight());
		int previewHeight = previewHeight(source.getWidth(), source.getHeight());
		List<ChatImageData.Frame> previewFrames = List.of(toPreviewPngFrame(source, 100));
		List<ChatImageData.Frame> sourceFrames = List.of(toPngFrame(source, 100));
		return new ChatImageData(previewWidth, previewHeight, previewFrames,
				source.getWidth(), source.getHeight(), sourceFrames);
	}

	private static byte[] encodePng(BufferedImage source) throws IOException {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		if (!ImageIO.write(source, "png", output)) {
			throw new IOException("Could not encode the image.");
		}
		return output.toByteArray();
	}

	private static void evictOldImages() {
		while (cachedBytes > MAX_CACHE_BYTES || IMAGES.size() > MAX_CACHE_ENTRIES) {
			ChatImageData removed = IMAGES.removeLeastRecentlyUsed();
			if (removed == null) {
				break;
			}
			cachedBytes -= removed.encodedSize();
		}
	}
}
