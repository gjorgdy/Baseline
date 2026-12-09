package eu.hexasis.baseline.discord;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class MojangProfileResolverTest {
	@Test
	@Tag("TestID=VCS-UT-MCR-001")
	void resolvesUsernameToMinecraftUuid() throws IOException {
		HttpServer server = profileServer(200,
				"{\"id\":\"0123456789abcdef0123456789abcdef\",\"name\":\"ExamplePlayer\"}");
		try {
			assertEquals(Optional.of(UUID.fromString("01234567-89ab-cdef-0123-456789abcdef")),
					resolver(server).resolve("ExamplePlayer").join());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MCR-002")
	void returnsEmptyWhenUsernameHasNoProfile() throws IOException {
		HttpServer server = profileServer(204, "");
		try {
			assertEquals(Optional.empty(), resolver(server).resolve("UnknownPlayer").join());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MCR-003")
	void rejectsInvalidMinecraftUsernamesBeforeMakingARequest() {
		MojangProfileResolver resolver = new MojangProfileResolver();

		assertThrows(IllegalArgumentException.class, () -> resolver.resolve("not a username"));
	}

	@Test
	@Tag("TestID=VCS-UT-MCR-004")
	void rejectsMalformedProfileResponses() throws IOException {
		HttpServer server = profileServer(200, "{}");
		try {
			assertThrows(CompletionException.class, () -> resolver(server).resolve("ExamplePlayer").join());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MCR-005")
	void resolvesMinecraftUuidToCurrentUsername() throws IOException {
		HttpServer server = profileServer(200,
				"{\"id\":\"0123456789abcdef0123456789abcdef\",\"name\":\"ExamplePlayer\"}");
		try {
			assertEquals(Optional.of("ExamplePlayer"), resolver(server).resolveUsername(
					UUID.fromString("01234567-89ab-cdef-0123-456789abcdef")).join());
		} finally {
			server.stop(0);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MCR-006")
	void returnsEmptyWhenMinecraftUuidHasNoProfile() throws IOException {
		HttpServer server = profileServer(404, "");
		try {
			assertEquals(Optional.empty(), resolver(server).resolveUsername(
					UUID.fromString("01234567-89ab-cdef-0123-456789abcdef")).join());
		} finally {
			server.stop(0);
		}
	}

	private static HttpServer profileServer(int status, String body) throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/profiles/", exchange -> {
			byte[] responseBody = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, responseBody.length == 0 ? -1 : responseBody.length);
			if (responseBody.length > 0) {
				exchange.getResponseBody().write(responseBody);
			}
			exchange.close();
		});
		server.start();
		return server;
	}

	private static MojangProfileResolver resolver(HttpServer server) {
		URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/profiles/");
		return new MojangProfileResolver(HttpClient.newHttpClient(), endpoint);
	}
}