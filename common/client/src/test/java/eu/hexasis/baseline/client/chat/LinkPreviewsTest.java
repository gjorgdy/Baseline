package eu.hexasis.baseline.client.chat;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkPreviewsTest {
	@Test
	@Tag("TestID=VCS-UT-LCP-001")
	void createsLoadingPlaceholderThatRetainsItsSourceUrl() {
		String sourceUrl = "https://example.com/article";

		LinkPreview preview = LinkPreview.loading(sourceUrl);

		assertEquals("Loading preview...", preview.title());
		assertEquals(sourceUrl, preview.sourceUrl());
		assertTrue(preview.loading());
	}

	@Test
	@Tag("TestID=VCS-UT-LCP-003")
	void fetchesDocumentsThroughTheAddressPinnedHttpClient() throws Exception {
		InetAddress loopbackAddress = InetAddress.getByName("127.0.0.1");
		String hostname = "metadata.example.test";
		String html = "<html><title>Pinned preview</title></html>";
		AtomicInteger resolutions = new AtomicInteger();
		AtomicReference<String> requestHost = new AtomicReference<>();
		HttpServer server = HttpServer.create(new InetSocketAddress(loopbackAddress, 0), 0);
		server.createContext("/article", exchange -> {
			requestHost.set(exchange.getRequestHeaders().getFirst("Host"));
			byte[] body = html.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		try {
			PinnedHttpClient httpClient = new PinnedHttpClient(host -> {
				assertEquals(hostname, host);
				resolutions.incrementAndGet();
				return new InetAddress[]{loopbackAddress};
			}, InetAddress::isLoopbackAddress);
			String url = "http://" + hostname + ":" + server.getAddress().getPort() + "/article";

			LinkPreviews.FetchedDocument document = LinkPreviews.fetchDocument(
					url, "text/html", "text/html", 1024, httpClient);

			assertNotNull(document);
			assertEquals(html, document.body());
			assertEquals(1, resolutions.get());
			assertEquals(hostname + ":" + server.getAddress().getPort(), requestHost.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-002")
	void parsesOpenGraphFieldsAndResolvesRelativeImages() {
		LinkPreview preview = LinkPreviews.parseHtml("""
				<html><head>
				<meta content="Example &amp; More" property="og:site_name">
				<meta property="og:title" content="A useful title">
				<meta name="description" content="Page description">
				<meta property="og:image" content="/images/preview.png?size=large">
				</head></html>
				""", URI.create("https://example.com/articles/one"));

		assertEquals("A useful title", preview.title());
		assertEquals("Page description", preview.description());
		assertEquals("Example & More", preview.siteName());
		assertEquals("https://example.com/images/preview.png?size=large", preview.imageUrl());
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-003")
	void rejectsNonHttpOpenGraphImageUrls() {
		LinkPreview preview = LinkPreviews.parseHtml("""
				<meta property="og:title" content="Example">
				<meta property="og:image" content="javascript:alert(1)">
				""", URI.create("https://example.com/page"));

		assertEquals("Example", preview.title());
		assertNull(preview.imageUrl());
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-005")
	void resolvesTenorAndGiphyOpenGraphThumbnails() {
		LinkPreview tenor = LinkPreviews.parseHtml("""
				<meta property="og:title" content="Tenor GIF">
				<meta property="og:image" content="https://media.tenor.com/abc123/tenor.gif">
				""", URI.create("https://tenor.com/view/funny-123"));
		LinkPreview giphy = LinkPreviews.parseHtml("""
				<meta property="og:title" content="Giphy GIF">
				<meta property="og:image:secure_url" content="https://media.giphy.com/media/abc123/giphy.gif">
				""", URI.create("https://giphy.com/gifs/funny-abc123"));

		assertEquals("https://media.tenor.com/abc123/tenor.gif", tenor.imageUrl());
		assertEquals("https://media.giphy.com/media/abc123/giphy.gif", giphy.imageUrl());
		assertTrue(ImagePreviews.isPreviewMediaUrl(tenor.imageUrl()));
		assertTrue(ImagePreviews.isPreviewMediaUrl(giphy.imageUrl()));
	}
}
