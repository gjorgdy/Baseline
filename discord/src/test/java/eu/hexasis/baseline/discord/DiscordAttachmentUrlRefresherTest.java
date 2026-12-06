package eu.hexasis.baseline.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class DiscordAttachmentUrlRefresherTest {
	@Test
	@Tag("TestID:VCS-UT-DIS-009")
	void removesResolvedRawGifLinkAndAddsSignedMediaProxyUrl() throws Exception {
		String originalUrl = "https://cdn.discordapp.com/attachments/123/456/caption.gif";
		String signedCdnUrl = originalUrl + "?ex=6b1554b9&is=6b140339&hm=abc123";
		String signedProxyUrl = "https://media.discordapp.net/attachments/123/456/caption.gif"
				+ "?ex=6b1554b9&is=6b140339&hm=abc123";
		String message = "Look at this " + originalUrl + ".";
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api/v10/attachments/refresh-urls", exchange -> {
			JsonObject request = JsonParser.parseString(
					new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
			assertEquals("Bot test-token", exchange.getRequestHeaders().getFirst("Authorization"));
			assertEquals(originalUrl, request.getAsJsonArray("attachment_urls").get(0).getAsString());
			byte[] response = ("{\"refreshed_urls\":[{\"original\":\"" + originalUrl
					+ "\",\"refreshed\":\"" + signedCdnUrl + "\"}]}").getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, response.length);
			exchange.getResponseBody().write(response);
			exchange.close();
		});
		server.start();
		try {
			URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort()
					+ "/api/v10/attachments/refresh-urls");
			DiscordAttachmentUrlRefresher refresher = new DiscordAttachmentUrlRefresher(
					"test-token", HttpClient.newHttpClient(), endpoint);

			DiscordAttachmentRefreshResult result = refresher.refreshRawGifLinks(message);
			assertEquals("Look at this.", result.message());
			assertEquals(List.of(signedProxyUrl), result.mediaUrls());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-010")
	void leavesNonDiscordGifLinksUntouchedWithoutRequestingRefresh() throws Exception {
		String message = "https://example.com/caption.gif";
		DiscordAttachmentUrlRefresher refresher = new DiscordAttachmentUrlRefresher(
				"test-token", HttpClient.newHttpClient(), URI.create("http://127.0.0.1:1/refresh"));

		DiscordAttachmentRefreshResult result = refresher.refreshRawGifLinks(message);
		assertEquals(message, result.message());
		assertEquals(List.of(), result.mediaUrls());
	}

	@Test
	@Tag("TestID:VCS-UT-DIS-011")
	void keepsOriginalGifLinkWhenRefreshEndpointFails() throws Exception {
		String message = "https://cdn.discordapp.com/attachments/123/456/caption.gif";
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/refresh", exchange -> {
			exchange.sendResponseHeaders(503, -1);
			exchange.close();
		});
		server.start();
		try {
			URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/refresh");
			DiscordAttachmentUrlRefresher refresher = new DiscordAttachmentUrlRefresher(
					"test-token", HttpClient.newHttpClient(), endpoint);

			DiscordAttachmentRefreshResult result = refresher.refreshRawGifLinks(message);
			assertEquals(message, result.message());
			assertEquals(List.of(), result.mediaUrls());
		} finally {
			server.stop(0);
		}
	}
}