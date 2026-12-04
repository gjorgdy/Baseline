package eu.hexasis.baseline.client;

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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
	private static final int MAX_CACHE_BYTES = 24 * 1024 * 1024;
	private static final int MAX_REDIRECTS = 3;
	private static final long FAILURE_RETRY_MILLIS = TimeUnit.MINUTES.toMillis(1);
	private static final Map<String, ChatImageData> IMAGES = new LinkedHashMap<>(16, 0.75f, true);
	private static final Map<String, Long> FAILURES = new LinkedHashMap<>();
	private static final Set<String> PENDING = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static final ThreadPoolExecutor DOWNLOADS = new ThreadPoolExecutor(
			2, 2, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(128),
			new ChatImageDownloadThreadFactory(), new ThreadPoolExecutor.AbortPolicy());
	private static int cachedBytes;

	private ChatImageCache() {
	}

	static ChatImageData get(String url) {
		synchronized (IMAGES) {
			return IMAGES.get(url);
		}
	}

	static boolean hasFailed(String url) {
		synchronized (IMAGES) {
			Long failedAt = FAILURES.get(url);
			return failedAt != null && System.currentTimeMillis() - failedAt < FAILURE_RETRY_MILLIS;
		}
	}

	static void request(String url) {
		synchronized (IMAGES) {
			if (IMAGES.containsKey(url) || PENDING.contains(url)) {
				return;
			}
			Long failedAt = FAILURES.get(url);
			if (failedAt != null && System.currentTimeMillis() - failedAt < FAILURE_RETRY_MILLIS) {
				return;
			}
			FAILURES.remove(url);
			PENDING.add(url);
		}
		try {
			DOWNLOADS.execute(() -> {
				try {
					ChatImageData image = download(url);
					if (image == null) {
						markFailed(url);
						return;
					}
					synchronized (IMAGES) {
						IMAGES.put(url, image);
						cachedBytes += image.encodedSize();
						evictOldImages();
					}
				} catch (IOException | RuntimeException exception) {
					markFailed(url);
					LOGGER.log(System.Logger.Level.WARNING, "Could not load chat media.", exception);
				} finally {
					PENDING.remove(url);
				}
			});
		} catch (java.util.concurrent.RejectedExecutionException exception) {
			PENDING.remove(url);
			markFailed(url);
			LOGGER.log(System.Logger.Level.WARNING, "Chat image download queue is full.");
		}
	}

	private static void markFailed(String url) {
		synchronized (IMAGES) {
			FAILURES.put(url, System.currentTimeMillis());
			while (FAILURES.size() > 256) {
				FAILURES.remove(FAILURES.keySet().iterator().next());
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
		return decodeAndResize(body);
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

	private static void validateRemoteUri(URI uri) throws IOException {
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

	private static ChatImageData decodeAndResize(byte[] bytes) throws IOException {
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
					throw new IOException("Image dimensions exceed the preview limit.");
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
			int frameCount = Math.min(totalFrames, MAX_ANIMATION_FRAMES);
			double totalDuration = metadata.getTotalDuration();
			int frameDuration = Double.isFinite(totalDuration) && totalDuration > 0
					? (int) Math.max(40, Math.min(1000, Math.round(totalDuration * 1000 / frameCount)))
					: 100;
			List<ChatImageData.Frame> frames = new ArrayList<>(frameCount);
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
				frames.add(toPngFrame(decoded, frameDuration));
			}
			if (frames.isEmpty()) {
				throw new IOException("Video has no decodable frames.");
			}
			return new ChatImageData(width, height, frames);
		} catch (JCodecException exception) {
			throw new IOException("Could not decode the MP4 preview.", exception);
		}
	}

	private static ChatImageData decodeGif(ImageReader reader) throws IOException {
		int frameCount = Math.min(reader.getNumImages(true), MAX_ANIMATION_FRAMES);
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
			throw new IOException("GIF dimensions exceed the preview limit.");
		}

		BufferedImage canvas = new BufferedImage(canvasWidth, canvasHeight, BufferedImage.TYPE_INT_ARGB);
		List<ChatImageData.Frame> frames = new ArrayList<>(frameCount);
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
			frames.add(toPngFrame(canvas, Math.max(2, delay) * 10));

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
		double scale = Math.min(1.0, Math.min(512.0 / canvasWidth, 384.0 / canvasHeight));
		int width = Math.max(1, (int) Math.round(canvasWidth * scale));
		int height = Math.max(1, (int) Math.round(canvasHeight * scale));
		return new ChatImageData(width, height, frames);
	}

	private static ChatImageData.Frame toPngFrame(BufferedImage source, int durationMillis) throws IOException {
		double scale = Math.min(1.0, Math.min(512.0 / source.getWidth(), 384.0 / source.getHeight()));
		int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
		int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
		BufferedImage resized = resize(source, width, height);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		if (!ImageIO.write(resized, "png", output)) {
			throw new IOException("Could not encode the GIF preview frame.");
		}
		return new ChatImageData.Frame(output.toByteArray(), durationMillis);
	}

	private static BufferedImage resize(BufferedImage source, int width, int height) {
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
		double scale = Math.min(1.0, Math.min(512.0 / source.getWidth(), 384.0 / source.getHeight()));
		int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
		int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
		BufferedImage preview = resize(source, width, height);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		if (!ImageIO.write(preview, "png", output)) {
			throw new IOException("Could not encode the image preview.");
		}
		return new ChatImageData(width, height, output.toByteArray());
	}

	private static void evictOldImages() {
		Iterator<Map.Entry<String, ChatImageData>> iterator = IMAGES.entrySet().iterator();
		while (cachedBytes > MAX_CACHE_BYTES && iterator.hasNext()) {
			ChatImageData removed = iterator.next().getValue();
			cachedBytes -= removed.encodedSize();
			iterator.remove();
		}
	}
}
