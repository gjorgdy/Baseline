package eu.hexasis.baseline.discord;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class PlayerDbProfileResolverTest {
	private static final UUID PROFILE_ID = UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");

	@Test
	@Tag("TestID=VCS-UT-PDB-001")
	void resolvesMinecraftUsernameAndSendsIdentifyingUserAgent() throws IOException {
		AtomicReference<String> userAgent = new AtomicReference<>();
		HttpServer server = playerDbServer(200, foundPlayer("ExamplePlayer", PROFILE_ID), exchange ->
				userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent")));
		try {
			assertEquals(Optional.of(PROFILE_ID), resolver(server).resolve("minecraft", "ExamplePlayer").join());
			assertEquals("Baseline central tests", userAgent.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-PDB-002")
	void resolvesHytaleUsernameAndEncodesThePathSegment() throws IOException {
		AtomicReference<String> requestPath = new AtomicReference<>();
		HttpServer server = playerDbServer(200, foundPlayer("Hytale Player", PROFILE_ID), exchange ->
				requestPath.set(exchange.getRequestURI().getRawPath()));
		try {
			assertEquals(Optional.of(PROFILE_ID), resolver(server).resolve("hytale", "Hytale Player").join());
			assertEquals("/api/player/hytale/Hytale%20Player", requestPath.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-PDB-003")
	void resolvesUuidToCurrentUsernameForEitherPlatform() throws IOException {
		HttpServer server = playerDbServer(200, foundPlayer("ExamplePlayer", PROFILE_ID), ignored -> { });
		try {
			PlayerDbProfileResolver resolver = resolver(server);
			assertEquals(Optional.of("ExamplePlayer"), resolver.resolveUsername("minecraft", PROFILE_ID).join());
			assertEquals(Optional.of("ExamplePlayer"), resolver.resolveUsername("hytale", PROFILE_ID).join());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-PDB-004")
	void returnsEmptyWhenPlayerDbReportsNoMatchingProfile() throws IOException {
		HttpServer server = playerDbServer(200,
				"{\"success\":false,\"code\":\"player.not_found\",\"data\":{}}", ignored -> { });
		try {
			assertEquals(Optional.empty(), resolver(server).resolve("hytale", "MissingPlayer").join());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-PDB-005")
	void rejectsInvalidPlatformsAndMalformedProfiles() throws IOException {
		PlayerDbProfileResolver defaultResolver = new PlayerDbProfileResolver(
				HttpClient.newHttpClient(), URI.create("http://127.0.0.1/api/player/"), "Baseline central tests");
		assertThrows(IllegalArgumentException.class, () -> defaultResolver.resolve("discord", "ExamplePlayer"));

		HttpServer server = playerDbServer(200,
				"{\"success\":true,\"data\":{\"player\":{\"id\":\"invalid\"}}}", ignored -> { });
		try {
			assertThrows(CompletionException.class,
					() -> resolver(server).resolve("minecraft", "ExamplePlayer").join());
		} finally {
			server.stop(0);
		}
	}

	private static HttpServer playerDbServer(int status, String body, java.util.function.Consumer<HttpExchange> request)
			throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api/player/", exchange -> {
			request.accept(exchange);
			byte[] responseBody = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, responseBody.length);
			exchange.getResponseBody().write(responseBody);
			exchange.close();
		});
		server.start();
		return server;
	}

	private static String foundPlayer(String username, UUID playerId) {
		return "{\"success\":true,\"code\":\"player.found\",\"data\":{\"player\":{\"username\":\""
				+ username + "\",\"id\":\"" + playerId + "\"}}}";
	}

	private static PlayerDbProfileResolver resolver(HttpServer server) {
		URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api/player/");
		return new PlayerDbProfileResolver(HttpClient.newHttpClient(), endpoint, "Baseline central tests");
	}
}