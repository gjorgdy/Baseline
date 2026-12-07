package eu.hexasis.baseline.admin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AdminPanelTest {
	@Test
	@Tag("TestID=VCS-UT-WEB-001")
	void servesDashboardAndSameOriginActionApi() throws Exception {
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				JsonObject response = new JsonObject();
				response.addProperty("ready", true);
				return response;
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "performed: " + action + " with " + fields.get("nickname").getAsString();
			}
		};
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());

			HttpResponse<String> page = client.send(
					HttpRequest.newBuilder(baseUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(200, page.statusCode());
			assertTrue(page.body().contains("Baseline Admin"));
			assertFalse(page.body().contains("id=\"command\""));
			assertTrue(page.body().contains("data-action=\"account.create\""));
			assertTrue(page.body().contains("data-action=\"discord.role.parent\""));
			assertEquals("DENY", page.headers().firstValue("X-Frame-Options").orElseThrow());

			HttpResponse<String> overview = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/overview")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, overview.statusCode());
			assertTrue(JsonParser.parseString(overview.body()).getAsJsonObject().get("ready").getAsBoolean());

			HttpResponse<String> action = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/action"))
							.header("Content-Type", "application/json")
							.POST(HttpRequest.BodyPublishers.ofString(
									"{\"action\":\"account.create\",\"fields\":{\"nickname\":\"Alice\"}}"))
							.build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(200, action.statusCode());
			assertEquals("performed: account.create with Alice", JsonParser.parseString(action.body())
					.getAsJsonObject().get("message").getAsString());

			HttpResponse<String> command = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/command")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(404, command.statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-002")
	void refusesNonLoopbackBindAddresses() throws Exception {
		InetSocketAddress externalAddress = new InetSocketAddress(InetAddress.getByName("0.0.0.0"), 0);
		assertThrows(IllegalArgumentException.class,
				() -> new AdminPanel(externalAddress, emptyAdminPanelService()));
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-003")
	void rejectsNonJsonActionRequests() throws Exception {
		try (AdminPanel panel = new AdminPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				emptyAdminPanelService())) {
			panel.start();
			HttpResponse<String> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + panel.port() + "/api/action"))
							.header("Content-Type", "text/plain")
							.POST(HttpRequest.BodyPublishers.ofString("account.create"))
							.build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(415, response.statusCode());
		}
	}

	private static AdminPanelService emptyAdminPanelService() {
		return new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}
		};
	}
}