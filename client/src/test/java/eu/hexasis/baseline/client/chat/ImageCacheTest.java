package eu.hexasis.baseline.client.chat;

import com.sun.net.httpserver.HttpServer;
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
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageCacheTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-MVW-024")
	void increasesRetryDelayUntilItRepeatsEveryMinute() {
		assertEquals(List.of(1L, 3L, 10L, 30L, 60L, 60L, 60L),
				java.util.stream.IntStream.rangeClosed(1, 7)
						.mapToLong(ImageCache::retryDelaySeconds)
						.boxed()
						.toList());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-025")
	void retriesTransientMediaFailureAfterTheInitialDelay() throws Exception {
		byte[] imageBytes = onePixelPng();
		AtomicInteger attempts = new AtomicInteger();
		List<Long> attemptTimes = new CopyOnWriteArrayList<>();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		try {
			InetAddress loopbackAddress = InetAddress.getByName("127.0.0.1");
			PinnedHttpClient httpClient = new PinnedHttpClient(
					host -> new InetAddress[]{loopbackAddress}, InetAddress::isLoopbackAddress);
			String path = "/" + UUID.randomUUID() + ".png";
			server.createContext(path, exchange -> {
				attemptTimes.add(System.nanoTime());
				if (attempts.incrementAndGet() == 1) {
					exchange.sendResponseHeaders(503, -1);
				} else {
					exchange.getResponseHeaders().add("Content-Type", "image/png");
					exchange.sendResponseHeaders(200, imageBytes.length);
					exchange.getResponseBody().write(imageBytes);
				}
				exchange.close();
			});
			server.start();
			String url = "http://127.0.0.1:" + server.getAddress().getPort() + path;
			ImageCache.request(url, httpClient);
			long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
			while (!ImageCache.contains(url) && System.nanoTime() < timeout) {
				Thread.sleep(10L);
			}
			assertTrue(ImageCache.contains(url));
			assertEquals(2, attempts.get());
			assertTrue(attemptTimes.get(1) - attemptTimes.get(0) >= TimeUnit.MILLISECONDS.toNanos(900));
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-012")
	void rejectsReservedAddressRangesForRemoteMedia() {
		for (String address : List.of(
				"http://100.64.0.1/image.png",
				"http://192.0.2.1/image.png",
				"http://198.51.100.1/image.png",
				"http://[2001:db8::1]/image.png")) {
			assertThrows(IOException.class, () -> ImageCache.validateRemoteUri(URI.create(address)), address);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-013")
	void pinsRedirectRequestsToEachValidatedAddress() throws Exception {
		byte[] imageBytes = onePixelPng();
		List<String> resolvedHosts = new CopyOnWriteArrayList<>();
		List<String> requestHosts = new CopyOnWriteArrayList<>();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		int port = server.getAddress().getPort();
		server.createContext("/redirect", exchange -> {
			requestHosts.add(exchange.getRequestHeaders().getFirst("Host"));
			exchange.getResponseHeaders().add("Location", "http://cdn.test:" + port + "/image.png");
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
		server.createContext("/redirect-private", exchange -> {
			requestHosts.add(exchange.getRequestHeaders().getFirst("Host"));
			exchange.getResponseHeaders().add("Location", "http://reserved.test:" + port + "/image.png");
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
		server.createContext("/image.png", exchange -> {
			requestHosts.add(exchange.getRequestHeaders().getFirst("Host"));
			exchange.getResponseHeaders().add("Content-Type", "image/png");
			exchange.sendResponseHeaders(200, 0);
			exchange.getResponseBody().write(imageBytes);
			exchange.close();
		});
		server.start();
		try {
			InetAddress loopbackAddress = InetAddress.getByName("127.0.0.1");
			InetAddress reservedAddress = InetAddress.getByName("192.0.2.1");
			PinnedHttpClient httpClient = new PinnedHttpClient(host -> {
				resolvedHosts.add(host);
				return new InetAddress[]{host.equals("reserved.test") ? reservedAddress : loopbackAddress};
			}, address -> address.isLoopbackAddress() || PinnedHttpClient.isPublicAddress(address));

			ImageData downloaded = ImageCache.download("http://origin.test:" + port + "/redirect", httpClient);
			assertNotNull(downloaded);
			assertEquals(List.of("origin.test", "cdn.test"), resolvedHosts);
			assertEquals(List.of("origin.test:" + port, "cdn.test:" + port), requestHosts);

			resolvedHosts.clear();
			requestHosts.clear();
			assertThrows(IOException.class, () -> ImageCache.download(
					"http://origin.test:" + port + "/redirect-private", httpClient));
			assertEquals(List.of("origin.test", "reserved.test"), resolvedHosts);
			assertEquals(List.of("origin.test:" + port), requestHosts);
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-011")
	void retainsOnlyTheFiftyMostRecentlyUsedMediaEntries() {
		String keyPrefix = "https://example.com/session-cache/" + UUID.randomUUID() + "/";
		for (int index = 0; index < 50; index++) {
			ImageCache.cacheImage(keyPrefix + index, new ImageData(1, 1, new byte[]{1}));
		}

		ImageCache.get(keyPrefix + "0");
		ImageCache.cacheImage(keyPrefix + "50", new ImageData(1, 1, new byte[]{1}));

		assertNotNull(ImageCache.get(keyPrefix + "0"));
		assertNull(ImageCache.get(keyPrefix + "1"));
		assertNotNull(ImageCache.get(keyPrefix + "50"));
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

		ImageData image = ImageCache.decodeImage(encoded.toByteArray());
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
	@Tag("TestID=VCS-UT-MVW-015")
	void decodesStandardFourKUhdImagesForChatPreviews() throws Exception {
		BufferedImage source = new BufferedImage(3840, 2160, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream encoded = new ByteArrayOutputStream();
		ImageIO.write(source, "png", encoded);

		ImageData image = ImageCache.decodeImage(encoded.toByteArray());

		assertEquals(512, image.width());
		assertEquals(288, image.height());
		assertEquals(3840, image.sourceWidth());
		assertEquals(2160, image.sourceHeight());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-004")
	void preservesOriginalVideoFrameResolution() throws Exception {
		Path video = temporaryDirectory.resolve("preview.mp4");
		writeVideo(video);

		ImageData preview = ImageCache.decodeMp4(Files.readAllBytes(video));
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
	@Tag("TestID=VCS-UT-MVW-014")
	void downloadsDiscordProxiedVideoPreview() throws Exception {
		Path video = temporaryDirectory.resolve("proxy-preview.mp4");
		writeVideo(video);
		byte[] videoBytes = Files.readAllBytes(video);
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		server.createContext("/external/", exchange -> {
			exchange.getResponseHeaders().add("Content-Type", "video/mp4");
			exchange.sendResponseHeaders(200, videoBytes.length);
			exchange.getResponseBody().write(videoBytes);
			exchange.close();
		});
		server.start();
		try {
			InetAddress loopbackAddress = InetAddress.getByName("127.0.0.1");
			PinnedHttpClient httpClient = new PinnedHttpClient(
					host -> new InetAddress[]{loopbackAddress}, InetAddress::isLoopbackAddress);
			String proxyUrl = "http://media.discordapp.net:" + server.getAddress().getPort()
					+ "/external/hash/https/media.tenor.com/example.mp4";

			ImageData preview = ImageCache.download(proxyUrl, httpClient);

			assertEquals(6, preview.frameCount());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-016")
	void decodesSignedDiscordWebpUrlsWithoutChangingTheirQuery() throws Exception {
		byte[] webpBytes = Base64.getDecoder().decode(
				"UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==");
		List<String> requestTargets = new CopyOnWriteArrayList<>();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		server.createContext("/attachments/1/2/example.png", exchange -> {
			requestTargets.add(exchange.getRequestURI().toASCIIString());
			exchange.getResponseHeaders().add("Content-Type", "image/webp");
			exchange.sendResponseHeaders(200, webpBytes.length);
			exchange.getResponseBody().write(webpBytes);
			exchange.close();
		});
		server.start();
		try {
			InetAddress loopbackAddress = InetAddress.getByName("127.0.0.1");
			PinnedHttpClient httpClient = new PinnedHttpClient(
					host -> new InetAddress[]{loopbackAddress}, InetAddress::isLoopbackAddress);
			String mediaUrl = "http://media.discordapp.net:" + server.getAddress().getPort()
					+ "/attachments/1/2/example.png?ex=expiry&is=issued&hm=signature"
					+ "&format=webp&quality=lossless";

			ImageData image = ImageCache.download(mediaUrl, httpClient);

			assertEquals(1, image.width());
			assertEquals(1, image.height());
			assertEquals(List.of("/attachments/1/2/example.png?ex=expiry&is=issued&hm=signature"
					+ "&format=webp&quality=lossless"), requestTargets);
		} finally {
			server.stop(0);
		}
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

		ImageData image = ImageCache.decodeImage(encoded.toByteArray());
		BufferedImage fullFrame = ImageIO.read(new ByteArrayInputStream(image.sourceFramePngBytes(0)));

		assertEquals(512, image.width());
		assertEquals(341, image.height());
		assertEquals(600, image.sourceWidth());
		assertEquals(400, image.sourceHeight());
		assertEquals(2, image.frameCount());
		assertEquals(600, fullFrame.getWidth());
		assertEquals(400, fullFrame.getHeight());
	}

	private static byte[] onePixelPng() throws IOException {
		BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		ImageIO.write(image, "png", output);
		return output.toByteArray();
	}

	private static void writeVideo(Path video) throws IOException {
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
	}
}
