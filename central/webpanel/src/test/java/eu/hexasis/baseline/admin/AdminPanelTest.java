package eu.hexasis.baseline.admin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AdminPanelTest {
	@Test
	@Tag("TestID=VCS-UT-WEB-018")
	void allowsLoopbackPanelWithoutOidcAndRejectsWildcardBinding() throws Exception {
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService(), null)) {
			panel.start();
			HttpResponse<String> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + panel.port() + "/api/settings"))
							.GET().build(),
					HttpResponse.BodyHandlers.ofString());

			assertEquals(200, response.statusCode());
		}

		assertThrows(IllegalArgumentException.class, () -> new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("0.0.0.0"), 0), emptyAdminPanelService(), null));
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-025")
	void rendersBrandedErrorPagesForBrowserErrorsAndKeepsApiErrorsJson() throws Exception {
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService())) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());

			HttpResponse<String> notFound = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/missing-page")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(404, notFound.statusCode());
			assertTrue(notFound.headers().firstValue("Content-Type").orElseThrow().startsWith("text/html;"));
			assertTrue(notFound.body().contains("<header class=\"topbar-shell\">"));
			assertTrue(notFound.body().contains("href=\"./assets/favicon.png\""));
			assertTrue(notFound.body().contains("<img class=\"brand-mark\" src=\"./assets/favicon.png\" alt=\"\">"));
			assertTrue(notFound.body().contains("404"));
			assertTrue(notFound.body().contains("Not Found"));
			assertTrue(notFound.body().contains("href=\"/overview\""));
			assertTrue(notFound.body().contains("Go to Overview page"));

			HttpResponse<String> methodNotAllowed = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/overview"))
							.POST(HttpRequest.BodyPublishers.noBody()).build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(405, methodNotAllowed.statusCode());
			assertTrue(methodNotAllowed.body().contains("405"));
			assertTrue(methodNotAllowed.body().contains("Method Not Allowed"));

			HttpResponse<String> apiNotFound = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/missing")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(404, apiNotFound.statusCode());
			assertTrue(apiNotFound.headers().firstValue("Content-Type").orElseThrow()
					.startsWith("application/json;"));
			assertEquals("Not found", JsonParser.parseString(apiNotFound.body()).getAsJsonObject()
					.get("error").getAsString());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-026")
	void rendersTheConfiguredCentralServerNameInBrandedPages() throws Exception {
		AtomicReference<String> serverName = new AtomicReference<>("Production & <Central>");
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService(), null,
				System.currentTimeMillis(), serverName::get)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());

			HttpResponse<String> page = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/overview")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, page.statusCode());
			assertTrue(page.body().contains("name=\"baseline-server-name\" content=\"Production &amp; &lt;Central&gt;\""));

			serverName.set("Renamed Central");
			HttpResponse<String> notFound = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/missing-page")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertTrue(notFound.body().contains("<strong>Renamed Central</strong>"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-019")
	void servesEventStreamWithoutOidcOnLoopback() throws Exception {
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService(), null)) {
			panel.start();
			URI eventsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/events");
			HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(eventsUri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());

			assertEquals(200, response.statusCode());
			try (InputStream eventStream = response.body()) {
				assertEquals("{}", readNamedEventData(eventStream, "overview"));
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-023")
	void sendsCachedCentralStartupTimeWhenEventStreamConnects() throws Exception {
		long startupTimeMillis = 1_765_000_000_000L;
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				emptyAdminPanelService(), null, startupTimeMillis)) {
			panel.start();
			HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + panel.port() + "/api/events"))
							.GET().build(), HttpResponse.BodyHandlers.ofInputStream());

			assertEquals(200, response.statusCode());
			try (InputStream eventStream = response.body()) {
				assertEquals(Long.toString(startupTimeMillis), readNamedEventData(eventStream, "server-started"));
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-024")
	void streamsOnlyTwentyRecentAuditEntriesAndOmitsThemInViewerMode() throws Exception {
		AtomicInteger auditReads = new AtomicInteger();
		JsonArray auditEntries = new JsonArray();
		for (int index = 0; index < 25; index++) {
			JsonObject entry = new JsonObject();
			entry.addProperty("action", "action-" + index);
			auditEntries.add(entry);
		}
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public JsonArray auditLog() {
				auditReads.incrementAndGet();
				return auditEntries;
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "performed";
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());
			HttpClient client = HttpClient.newHttpClient();
			HttpResponse<InputStream> adminResponse = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/events")).GET().build(),
					HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream eventStream = adminResponse.body()) {
				JsonArray recentEntries = JsonParser.parseString(
						readNamedEventData(eventStream, "overview-audit")).getAsJsonArray();
				assertEquals(20, recentEntries.size());
				assertEquals("action-0", recentEntries.get(0).getAsJsonObject().get("action").getAsString());
				assertEquals("action-19", recentEntries.get(19).getAsJsonObject().get("action").getAsString());
			}

			HttpResponse<InputStream> viewerResponse = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/events?viewer=true")).GET().build(),
					HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream eventStream = viewerResponse.body()) {
				assertEquals("{}", readNamedEventData(eventStream, "overview"));
				assertEquals(1, auditReads.get());
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-008")
	void allowsWildcardBindingForContainerPortPublishing() throws Exception {
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("0.0.0.0"), 0), emptyAdminPanelService())) {
			panel.start();
			HttpResponse<String> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + panel.port() + "/health/live"))
							.GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, response.statusCode());
		}
		assertThrows(IllegalArgumentException.class, () -> newPanel(
				new InetSocketAddress(InetAddress.getByName("192.0.2.1"), 0), emptyAdminPanelService()));
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-010")
	void servesCentralSettingsAndAllowsOnlyGetRequests() throws Exception {
		JsonObject expectedSettings = JsonParser.parseString("""
				{"discordEnabled":false,"discordTokenConfigured":true,"websocketPath":"/"}
				""").getAsJsonObject();
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public JsonObject settings() {
				return expectedSettings;
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI settingsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/settings");
			HttpResponse<String> getResponse = client.send(
					HttpRequest.newBuilder(settingsUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(200, getResponse.statusCode());
			assertEquals(expectedSettings, JsonParser.parseString(getResponse.body()).getAsJsonObject());

			HttpResponse<String> postResponse = client.send(
					HttpRequest.newBuilder(settingsUri).POST(HttpRequest.BodyPublishers.noBody()).build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(405, postResponse.statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-012")
	void servesDiscordDiagnosticsAndDeliveryHistoryAsReadOnlyApis() throws Exception {
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService())) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI diagnosticsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/discord-diagnostics");
			URI deliveriesUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/discord-deliveries");
			HttpResponse<String> diagnostics = client.send(
					HttpRequest.newBuilder(diagnosticsUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			HttpResponse<String> deliveries = client.send(
					HttpRequest.newBuilder(deliveriesUri).GET().build(), HttpResponse.BodyHandlers.ofString());

			assertEquals(200, diagnostics.statusCode());
			assertEquals("[]", diagnostics.body());
			assertEquals(200, deliveries.statusCode());
			assertEquals("[]", deliveries.body());
			assertEquals(405, client.send(HttpRequest.newBuilder(deliveriesUri)
					.POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString()).statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-STA-001")
	void parsesAndValidatesStatisticsFilterParameters() throws Exception {
		String[] requestedRange = new String[1];
		String[] requestedServer = new String[1];
		String[] requestedUser = new String[1];
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}

			@Override
			public JsonObject playerStatistics(String range, String serverId, String userId) {
				requestedRange[0] = range;
				requestedServer[0] = serverId;
				requestedUser[0] = userId;
				return new JsonObject();
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI statisticsUri = URI.create("http://127.0.0.1:" + panel.port()
					+ "/api/statistics?range=30d&serverId=survival-1&userId=123e4567-e89b-12d3-a456-426614174000");

			HttpResponse<String> response = client.send(
					HttpRequest.newBuilder(statisticsUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(200, response.statusCode());
			assertEquals("30d", requestedRange[0]);
			assertEquals("survival-1", requestedServer[0]);
			assertEquals("123e4567-e89b-12d3-a456-426614174000", requestedUser[0]);

			HttpResponse<String> invalidParameter = client.send(
					HttpRequest.newBuilder(URI.create(statisticsUri + "&unexpected=private"))
							.GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(400, invalidParameter.statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-STA-002")
	void acceptsExplicitStartAndEndDatesForStatistics() throws Exception {
		String[] requestedDates = new String[3];
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}

			@Override
			public JsonObject playerStatistics(
					String range, String serverId, String userId, String startDate, String endDate) {
				requestedDates[0] = range;
				requestedDates[1] = startDate;
				requestedDates[2] = endDate;
				return new JsonObject();
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			URI statisticsUri = URI.create("http://127.0.0.1:" + panel.port()
					+ "/api/statistics?range=custom&startDate=2026-11-01&endDate=2026-11-07");

			HttpResponse<String> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(statisticsUri).GET().build(), HttpResponse.BodyHandlers.ofString());

			assertEquals(200, response.statusCode());
			assertEquals("custom", requestedDates[0]);
			assertEquals("2026-11-01", requestedDates[1]);
			assertEquals("2026-11-07", requestedDates[2]);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-GEO-005")
	void servesSessionGeographyWithOnlySupportedFilters() throws Exception {
		String[] requestedRange = new String[1];
		String[] requestedServer = new String[1];
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}

			@Override
			public JsonObject sessionGeography(String range, String serverId) {
				requestedRange[0] = range;
				requestedServer[0] = serverId;
				return JsonParser.parseString("{\"locations\":[]}").getAsJsonObject();
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI geographyUri = URI.create("http://127.0.0.1:" + panel.port()
					+ "/api/geography?range=30d&serverId=survival-1");

			HttpResponse<String> response = client.send(
					HttpRequest.newBuilder(geographyUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(200, response.statusCode());
		assertTrue(JsonParser.parseString(response.body()).getAsJsonObject().get("locations").isJsonArray());
		assertEquals("30d", requestedRange[0]);
		assertEquals("survival-1", requestedServer[0]);

		HttpResponse<String> invalidParameter = client.send(
				HttpRequest.newBuilder(URI.create(geographyUri + "&userId=private"))
						.GET().build(), HttpResponse.BodyHandlers.ofString());
		assertEquals(400, invalidParameter.statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-AUD-001")
	void exposesRecentAuditRecordsThroughReadOnlyEndpoint() throws Exception {
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService())) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI auditUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/audit");

			HttpResponse<String> response = client.send(
					HttpRequest.newBuilder(auditUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(200, response.statusCode());
			assertTrue(JsonParser.parseString(response.body()).isJsonArray());

			HttpResponse<String> rejectedMethod = client.send(
					HttpRequest.newBuilder(auditUri).POST(HttpRequest.BodyPublishers.noBody()).build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(405, rejectedMethod.statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HLT-001")
	void exposesOnlyReadinessSignalsOnHealthRoutes() throws Exception {
		AtomicBoolean ready = new AtomicBoolean(false);
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}

			@Override
			public boolean isReady() {
				return ready.get();
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());

			HttpResponse<String> liveness = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/health/live")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, liveness.statusCode());
			assertEquals("live", JsonParser.parseString(liveness.body()).getAsJsonObject()
					.get("status").getAsString());

			HttpResponse<String> readiness = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/health/ready")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(503, readiness.statusCode());
			assertEquals("starting", JsonParser.parseString(readiness.body()).getAsJsonObject()
					.get("status").getAsString());

			ready.set(true);
			HttpResponse<String> readyResponse = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/health/ready")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, readyResponse.statusCode());
			assertEquals("ready", JsonParser.parseString(readyResponse.body()).getAsJsonObject()
					.get("status").getAsString());

			HttpResponse<String> rejectedMethod = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/health/ready"))
							.POST(HttpRequest.BodyPublishers.noBody()).build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(405, rejectedMethod.statusCode());
		}
	}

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
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());

			HttpResponse<String> page = client.send(
					HttpRequest.newBuilder(baseUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(200, page.statusCode());
			assertTrue(page.body().contains("<div id=\"app\"></div>"));
			assertTrue(page.body().contains("<meta name=\"csrf-token\" content=\""
					+ TestAdminAuthenticator.CSRF_TOKEN + "\">"));
			assertTrue(page.body().contains("href=\"./assets/favicon.png\""));
			assertTrue(page.body().contains("href=\"/app.css\""));
			assertTrue(page.body().contains("id=\"theme-stylesheet\""));
			assertTrue(page.body().contains("src=\"/js/admin-app.js\""));
			assertFalse(page.body().contains("src=\"/js/app.js\""));
			assertEquals("DENY", page.headers().firstValue("X-Frame-Options").orElseThrow());
			assertEquals("strict-origin-when-cross-origin", page.headers().firstValue("Referrer-Policy").orElseThrow());
			assertTrue(page.headers().firstValue("Content-Security-Policy").orElseThrow()
					.contains("img-src 'self' https://tile.openstreetmap.org"));

			HttpResponse<byte[]> favicon = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/assets/favicon.png")).GET().build(),
					HttpResponse.BodyHandlers.ofByteArray());
			assertEquals(200, favicon.statusCode());
			assertEquals("image/png", favicon.headers().firstValue("Content-Type").orElseThrow());
			assertTrue(favicon.body().length > 0);

			HttpResponse<String> appBundle = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/js/admin-app.js")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, appBundle.statusCode());
			assertFalse(appBundle.body().contains("legacy-admin.js"));
			assertTrue(appBundle.body().contains("/api/events?viewer=true"));
			assertTrue(appBundle.body().contains("Servers"));
			assertTrue(appBundle.body().contains("view-roles"));

			HttpResponse<String> legacyBundle = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/js/legacy-admin.js")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(404, legacyBundle.statusCode());

			HttpResponse<String> retiredNotificationsModule = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/js/notifications.js")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(404, retiredNotificationsModule.statusCode());

			Map<String, String> scripts = fetchJavaScriptModules(client, baseUri);
			assertTrue(scripts.get("app.js").contains("connectOverviewEvents()"));
			assertTrue(scripts.get("users.js").contains("account.delete"));
			assertTrue(scripts.get("users.js").contains("createdAt.toLocaleDateString()"));
			assertTrue(scripts.get("users.js").contains("createdTime.title = createdAt.toLocaleString();"));
			assertTrue(scripts.get("users.js").contains("mergeButton.dataset.mergeAccountId = account.id;"));
			assertEquals(2, scripts.get("users.js").split(
					java.util.regex.Pattern.quote("row.append(idCell, nicknameCell, linksCell, rolesCell, createdCell, actionCell);"), -1).length - 1);
			assertTrue(scripts.get("links.js").contains("function updateMinecraftLinkRequirements(usernameInput, uuidInput)"));
			assertTrue(scripts.get("links.js").contains("identityCell.append(node(\"span\", \"identity\", link.externalId));"));
			assertTrue(scripts.get("servers.js").contains("server.delete"));
			assertEquals(2, scripts.get("servers.js").split(java.util.regex.Pattern.quote(
					"row.append(serverIdCell, nameCell, platformCell, profilePictureCell, statusCell, actionCell);"), -1).length - 1);
			assertTrue(scripts.get("channels.js").contains("channel.create"));
			assertTrue(scripts.get("channels.js").contains("channel.update"));
			assertTrue(scripts.get("channels.js").contains("channel.delete"));
			assertTrue(scripts.get("roles.js").contains(
					"renderRoleHierarchy(roles, data.roleParents || [], data.servers, centralServerName, centralServerId)"));
			assertTrue(scripts.get("server-scopes.js").contains("formatServerScope"));
			assertTrue(scripts.get("roles.js").contains("row.append(scopeCell, roleIdCell, nameCell, colorCell, priorityCell, parentCell, actionCell);"));
			assertTrue(scripts.get("mappings.js").contains("discord.channel.link"));
			assertTrue(scripts.get("overview.js").contains("baseline-admin-overview-updated"));
			assertTrue(appBundle.body().contains("discordChannels"));
			assertTrue(scripts.get("overview.js").contains("eventStream.addEventListener(\"overview-audit\""));
			assertTrue(scripts.get("overview.js").contains("new EventSource(url)"));
			assertTrue(scripts.get("overview.js").contains("/api/events?viewer=true"));
			assertTrue(scripts.get("overview.js").contains(": \"/api/events\""));
			assertTrue(scripts.get("overview.js").contains("addEventListener(\"server-started\""));
			assertTrue(scripts.get("server-startup.js").contains("baseline-central-startup-time"));
			assertTrue(scripts.get("actions.js").contains("window.confirm(confirmation)"));
			assertFalse(scripts.get("actions.js").contains("action-log"));
			assertTrue(scripts.get("theme.js").contains("const themeCookieName = \"baseline-admin-theme\";"));
			assertTrue(scripts.get("theme.js").contains("/themes/${selectedTheme}.css"));
			assertTrue(scripts.get("theme.js").contains("Max-Age=31536000; Path=/; SameSite=Lax"));
			assertTrue(scripts.get("player_stats.js").contains("Start date must not be after end date."));
			assertTrue(scripts.get("world_map.js").contains("baseline-admin-world-map-filter-change"));
			assertTrue(scripts.get("world_map.js").contains("https://tile.openstreetmap.org/1"));
			assertTrue(scripts.get("table-search.js").contains("Array.from(row.cells, getCellSearchText)"));
			assertTrue(scripts.get("table-search.js").contains("cell.querySelectorAll(\"input, select, textarea, button, time\")"));
			assertTrue(scripts.get("table-search.js").contains("new MutationObserver(updateFilter)"));
			assertTrue(scripts.get("table-search.js").contains("row.classList.contains(\"draft-row\")"));
			assertTrue(scripts.get("links.js").contains("link.username || \"—\""));
			assertFalse(scripts.get("links.js").contains("Not stored"));
			assertTrue(scripts.get("table-search.js").contains("const table = target?.closest(\"table\");"));
			assertTrue(scripts.get("table-search.js").contains("const body = target?.tagName === \"TBODY\" ? target : table?.tBodies[0];"));

			HttpResponse<String> styles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/app.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, styles.statusCode());
			assertTrue(styles.body().contains(".server-inventory-layout:has(> .server-details-panel[hidden]) { grid-template-columns: minmax(0, 1fr); }"));
			assertFalse(styles.body().contains("table:has(th[data-actions-column]) { width: 100%; table-layout: fixed; }"));
			assertTrue(styles.body().contains("table.account-identity-table { table-layout: auto; }"));
			assertTrue(styles.body().contains("table.account-identity-table th:nth-child(1), table.account-identity-table td:nth-child(1) { width: 180px; }"));
			assertTrue(styles.body().contains("table.account-identity-table th:nth-child(2), table.account-identity-table td:nth-child(2) { width: 150px; }"));
			assertTrue(styles.body().contains("#view-links table.account-identity-table td:first-child { width: 220px; }"));
			assertTrue(styles.body().contains("table.viewer-mode-actions-hidden th[data-actions-column],"));
			assertTrue(styles.body().contains("table.viewer-mode-actions-hidden td[data-actions-cell] { display: none !important; width: 0; min-width: 0; padding: 0; border: 0; }"));
			assertTrue(styles.body().contains("table.scope-resource-table { table-layout: fixed; }"));
			assertTrue(styles.body().contains("table.scope-resource-table th:nth-child(-n+2), table.scope-resource-table td:nth-child(-n+2) { width: 20%; }"));
			assertTrue(styles.body().contains("table.scope-resource-table th:last-child, table.scope-resource-table td:last-child:not([colspan]) { width: 120px; }"));
			assertTrue(styles.body().contains("table.discord-mapping-table { width: 100%; min-width: 520px; table-layout: fixed; }"));
			assertTrue(styles.body().contains("table.discord-mapping-table th:nth-child(-n+2), table.discord-mapping-table td:nth-child(-n+2) { width: calc(50% - 58px); }"));
			assertTrue(styles.body().contains("table.discord-mapping-table th:nth-child(3), table.discord-mapping-table td:nth-child(3) { width: 116px; }"));
			assertTrue(styles.body().contains("th:last-child, td:last-child:not([colspan]) { width: 1%; white-space: nowrap; text-align: right; }"));
			assertTrue(styles.body().contains("td:last-child:not([colspan]) > .resource-actions, td:last-child:not([colspan]) > .server-actions { justify-content: flex-end; }"));
			assertTrue(styles.body().contains("button[data-create-resource] { padding: 6px 9px; color: var(--button-text); border-color: var(--button-border); background: var(--button-background); }"));
			assertTrue(styles.body().contains("button[data-create-resource]:hover { color: var(--button-text); border-color: var(--button-border); background: var(--button-hover-background); }"));
			assertTrue(styles.body().contains(".nav-group { display: grid; gap: 5px; }"));
			assertTrue(styles.body().contains(".page-filter-panel { padding: 10px; border: 1px solid var(--border); border-left: 2px solid var(--accent); background: var(--surface); }"));
			assertTrue(styles.body().contains(".filter-info { position: relative; align-self: end; }"));
			assertTrue(styles.body().contains(".filter-info-tooltip { display: none; position: absolute;"));
			assertTrue(styles.body().contains(".filter-info:hover .filter-info-tooltip, .filter-info:focus-within .filter-info-tooltip { display: block; }"));
			assertTrue(styles.body().contains(".overview-grid { grid-auto-rows: 1fr; }"));
			assertTrue(styles.body().contains(".overview-trend-panel { display: flex; flex-direction: column; }"));
			assertTrue(styles.body().contains(".overview-trend-panel .overview-activity-trend { display: flex; flex: 1; flex-direction: column; min-height: 0; }"));
			assertTrue(styles.body().contains(".overview-trend-chart { display: block; flex: 1; width: 100%; min-height: 0; height: 100%; overflow: visible; }"));
			assertTrue(styles.body().contains(".overview-list-scroll { gap: 0; max-height: 180px; padding-right: 4px; overflow-y: auto; overscroll-behavior: contain; }"));
			assertTrue(styles.body().contains(".overview-player-list { max-height: 108px; }"));
			assertTrue(styles.body().contains(".overview-server-list { max-height: 168px; }"));
			assertTrue(styles.body().contains(".overview-player-list .list-row { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 12px; }"));
			assertTrue(styles.body().contains(".overview-player-name, .overview-server-name { display: inline-flex; align-items: center; justify-self: start; gap: 5px; min-width: 0; }"));
			assertTrue(styles.body().contains(".overview-goto-button, .account-links-button, .link-account-action-button { display: inline-grid; flex: none; place-items: center; width: 16px; height: 16px; padding: 0; color: inherit; border: 0; background: transparent; box-shadow: none; line-height: 1; vertical-align: middle; }"));
			assertTrue(styles.body().contains(".overview-goto-button svg, .account-links-button svg, .link-account-action-button svg { display: block; width: 14px; height: 14px; }"));
			assertTrue(styles.body().contains(".overview-server-heading { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: center; gap: 8px; min-width: 0; }"));
			assertTrue(styles.body().contains(".overview-server-heading > .status { justify-self: end; }"));
			assertTrue(styles.body().contains(".overview-server-heading strong { min-width: 0; overflow-wrap: anywhere; font-size: 12px; font-weight: 500; }"));
			assertTrue(styles.body().contains(".overview-player-activity { display: grid; max-height: 132px; overflow-y: auto; overscroll-behavior: contain; }"));
			String normalizedStyles = styles.body().replaceAll("\\s+", " ");
			assertTrue(normalizedStyles.contains(".scroll-fade-active { -webkit-mask-image: linear-gradient(to bottom, #000 calc(100% - 24px), transparent 100%); mask-image: linear-gradient(to bottom, #000 calc(100% - 24px), transparent 100%); }"));
			assertTrue(styles.body().contains("#overview-audit-panel { display: flex; flex-direction: column; max-height: 300px; }"));
			assertTrue(styles.body().contains(".overview-player-activity-details strong { font-size: 12px; font-weight: 500; }"));
			assertTrue(styles.body().contains(".overview-audit-list { display: grid; flex: 1 1 auto; min-height: 0; overflow-y: auto; overscroll-behavior: contain; }"));
			assertTrue(styles.body().contains(".overview-audit-details strong { font-size: 12px; font-weight: 500; overflow-wrap: anywhere; }"));
			assertTrue(normalizedStyles.contains(".link-user-filter-control { display: grid; grid-template-columns: minmax(0, 1fr); gap: 5px; width: 100%; max-width: none; min-width: 0; margin: 0; }"));
			assertTrue(styles.body().contains("#view-operations .management-grid { margin-top: 0; }"));
			assertTrue(styles.body().contains(".activity-line-players { stroke: var(--accent); }"));
			assertTrue(styles.body().contains("#view-audit .audit-log-card { display: flex; flex-direction: column; max-height: 80vh; }"));
			assertTrue(styles.body().contains("#view-audit .audit-log-table-scroll { flex: 1 1 auto; min-height: 0; overflow-y: auto; }"));
			assertTrue(styles.body().contains("#view-audit .audit-log-table-scroll td:nth-child(3) { max-width: 40ch; white-space: normal; overflow-wrap: anywhere; }"));
			assertTrue(styles.body().contains(".world-map-attribution {"));
			assertTrue(styles.body().contains(".nav-group + .nav-group { margin-top: 5px; padding-top: 10px; border-top: 1px solid var(--border); }"));
			assertTrue(styles.body().contains(".theme-picker { position: relative; flex: 0 0 40px; height: 38px; }"));
			assertTrue(styles.body().contains(".heading-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; min-width: 0; }"));
			assertTrue(styles.body().contains(".resource-heading-actions { flex-wrap: nowrap; }"));
			assertTrue(styles.body().contains(".link-panel-summary .heading-actions { justify-content: flex-end; flex-wrap: nowrap; }"));
			assertTrue(styles.body().contains(".heading-actions .filter-control-with-clear input[data-table-search] { width: 100%; height: var(--link-panel-control-size); max-width: 100%; padding: 6px 9px; }"));
			assertTrue(styles.body().contains(".filter-control-with-clear { display: grid; grid-template-columns: minmax(0, 1fr) 32px; align-items: stretch; gap: 4px; width: 100%; min-width: 0; }"));
			assertTrue(styles.body().contains(".filter-control-with-clear > :first-child { width: 100%; min-width: 0; }"));
			assertTrue(styles.body().contains(".filter-clear-button { display: inline-flex; align-items: center; justify-content: center; width: 32px; min-height: 32px; padding: 0; font-size: 15px; letter-spacing: 0; line-height: 1; }"));
			assertTrue(styles.body().contains(".heading-actions button[data-create-resource] { flex: 0 0 auto; height: var(--link-panel-control-size); white-space: nowrap; }"));
			assertTrue(styles.body().contains(".account-link-id-cell { vertical-align: middle; }"));
			assertTrue(styles.body().contains("td { padding: 11px 8px; border-bottom: 1px solid var(--table-rule); vertical-align: middle; }"));
			assertFalse(styles.body().contains("minecraft-theme"));
			assertTrue(styles.body().contains(".topbar-shell { position: sticky; top: 0;"));
			assertTrue(styles.body().contains(".topbar-stack { display: contents; }"));
			assertTrue(styles.body().contains(".topbar-meta { display: flex; align-items: center; justify-content: space-between;"));
			assertTrue(styles.body().contains("main { max-width: 1600px; margin: 0 auto; padding: 0 clamp(20px, 5vw, 72px) 28px; }"));
			assertTrue(styles.body().contains(".navigation-toggle { display: inline-flex; align-items: center; justify-content: center; min-width: 40px; min-height: 38px; margin-left: auto; }"));
			assertTrue(styles.body().contains(".topbar-stack { position: sticky; top: 0; z-index: 10; display: block; }"));
			assertTrue(styles.body().contains(".topbar-shell { position: static; min-height: 58px; padding: 0; }"));
			assertTrue(styles.body().contains(".topbar-meta { position: static; flex-wrap: nowrap; height: var(--mobile-subheader-height); min-height: var(--mobile-subheader-height); padding: 6px 20px; border-top: 1px solid var(--border); border-bottom: 1px solid var(--border); background: var(--topbar-background); }"));
			assertTrue(styles.body().contains("main { padding-top: 38px; }"));
			assertTrue(styles.body().contains(".access-role { display: inline-flex; align-items: center; justify-content: center; height: 30px; padding: 0 7px;"));
			assertTrue(styles.body().contains(".icon-button { width: 30px; height: 30px; padding: 5px; }"));
			assertTrue(styles.body().contains(".workspace.navigation-open { position: fixed; inset: calc(var(--mobile-header-height) + var(--mobile-subheader-height)) 0 0;"));
			assertTrue(styles.body().contains(".workspace.navigation-open .sidebar { display: flex; flex-direction: column; min-height: 100%; }"));
			assertTrue(styles.body().contains(".table-scroll { max-width: 100%; min-width: 0; overflow-x: auto;"));
			assertTrue(styles.body().contains(".workspace.navigation-open .workspace-content { display: none; }"));
			assertTrue(styles.body().contains(".sidebar > .nav-group { display: grid; grid-template-columns: 1fr; }"));
			assertFalse(styles.body().contains(".action-log"));
			assertFalse(styles.body().contains("footer {"));
			assertTrue(styles.body().contains(".role-tree-children {"));
			assertTrue(styles.body().contains(".resource-actions, .server-actions { display: flex; flex-wrap: nowrap; align-items: center; gap: 8px; }"));
			assertTrue(styles.body().contains(".association-row { display: flex; flex-wrap: wrap; align-items: center; gap: 4px; }"));
			assertFalse(styles.body().contains(".role-hierarchy-layout {"));
			assertTrue(styles.body().contains("body::before { z-index: var(--overlay-z-index, 20);"));

			HttpResponse<String> bladeRunnerStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/themes/blade-runner.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, bladeRunnerStyles.statusCode());
			assertTrue(bladeRunnerStyles.body().contains("--accent: #a5e3d2"));
			assertFalse(bladeRunnerStyles.body().contains("--overlay-z-index: 0"));

			HttpResponse<String> minecraftStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/themes/minecraft.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, minecraftStyles.statusCode());
			assertTrue(minecraftStyles.body().contains("--accent: #ffca28"));
			assertTrue(minecraftStyles.body().contains("--background: #191817"));
			assertTrue(minecraftStyles.body().contains("--overlay-z-index: 0"));
			assertTrue(minecraftStyles.body().contains("Minecraft Ten"));

			HttpResponse<String> hytaleStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/themes/hytale.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, hytaleStyles.statusCode());
			assertTrue(hytaleStyles.body().contains("@import url(\"/themes/clean-dark.css\")"));
			assertTrue(hytaleStyles.body().contains("--background: #162039"));
			assertTrue(hytaleStyles.body().contains("--accent: #d29f32"));
			assertTrue(hytaleStyles.body().contains("--accent-strong: #fa9b36"));

			HttpResponse<String> cleanStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/themes/clean.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, cleanStyles.statusCode());
			assertTrue(cleanStyles.body().contains("color-scheme: light"));
			assertTrue(cleanStyles.body().contains("--text: #1d2939"));
			assertTrue(cleanStyles.body().contains("font-size: 14px"));
			assertTrue(cleanStyles.body().contains("--overlay-opacity: 0"));

			HttpResponse<String> cleanDarkStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/themes/clean-dark.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, cleanDarkStyles.statusCode());
			assertTrue(cleanDarkStyles.body().contains("@import url(\"/themes/clean.css\")"));
			assertTrue(cleanDarkStyles.body().contains("color-scheme: dark"));
			assertTrue(cleanDarkStyles.body().contains("--background: #101828"));
			assertTrue(cleanDarkStyles.body().contains("--text: #f2f4f7"));

			HttpResponse<String> cleanDarkerStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/themes/clean-darker.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, cleanDarkerStyles.statusCode());
			assertTrue(cleanDarkerStyles.body().contains("@import url(\"/themes/clean-dark.css\")"));
			assertTrue(cleanDarkerStyles.body().contains("--background: #000000"));
			assertTrue(cleanDarkerStyles.body().contains("--surface: #08090b"));
			assertTrue(cleanDarkerStyles.body().contains("--text: #f4f6f8"));
			assertTrue(cleanDarkerStyles.body().contains("--accent: #66e3ff"));

			HttpResponse<String> liquidGlassStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/themes/liquid-glass.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, liquidGlassStyles.statusCode());
			assertTrue(liquidGlassStyles.body().contains("--accent: #9cecff"));
			assertTrue(liquidGlassStyles.body().contains("--page-background: radial-gradient"));
			assertTrue(liquidGlassStyles.body().contains("backdrop-filter: blur(18px) saturate(1.4)"));

			for (String retiredTheme : List.of("amoled", "cyberpunk-2077", "nineties", "liquid-ass", "future-aero", "ice-cubes")) {
				HttpResponse<String> retiredStyles = client.send(
						HttpRequest.newBuilder(baseUri.resolve("/themes/" + retiredTheme + ".css")).GET().build(),
						HttpResponse.BodyHandlers.ofString());
				assertEquals(404, retiredStyles.statusCode(), retiredTheme);
			}

			HttpResponse<String> overview = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/overview")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, overview.statusCode());
			assertTrue(JsonParser.parseString(overview.body()).getAsJsonObject().get("ready").getAsBoolean());

			HttpResponse<String> action = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/action"))
							.header("Content-Type", "application/json")
							.header("Origin", baseUri.getScheme() + "://" + baseUri.getAuthority())
							.header("X-CSRF-Token", TestAdminAuthenticator.CSRF_TOKEN)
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
	void refusesPublicBindAddresses() throws Exception {
		InetSocketAddress externalAddress = new InetSocketAddress(InetAddress.getByName("192.0.2.1"), 0);
		assertThrows(IllegalArgumentException.class,
				() -> newPanel(externalAddress, emptyAdminPanelService()));
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-020")
	void servesTabPathsAndRejectsViewerWriteActions() throws Exception {
		AtomicInteger performedActions = new AtomicInteger();
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				performedActions.incrementAndGet();
				return "performed";
			}
		};
		try (AdminPanel panel = newPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				service, new TestAdminAuthenticator(false, false, true))) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());
			for (String path : List.of("/overview", "/statistics", "/world-map", "/accounts", "/links",
					"/roles", "/servers", "/channels", "/discord", "/operations", "/status", "/settings")) {
				HttpResponse<String> page = client.send(
						HttpRequest.newBuilder(baseUri.resolve(path))
								.header("Cookie", "baseline-admin-session=" + TestAdminAuthenticator.VIEWER_SESSION_ID)
								.GET().build(), HttpResponse.BodyHandlers.ofString());
				assertEquals(200, page.statusCode(), path);
				assertTrue(page.body().contains("data-auth-mode=\"oidc\""), path);
				assertTrue(page.body().contains("data-viewer-mode=\"true\""), path);
			}
			HttpResponse<String> auditPage = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/audit"))
							.header("Cookie", "baseline-admin-session=" + TestAdminAuthenticator.VIEWER_SESSION_ID)
							.GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(302, auditPage.statusCode());
			assertEquals("/overview", auditPage.headers().firstValue("Location").orElseThrow());

			HttpResponse<String> auditApi = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/audit"))
							.header("Cookie", "baseline-admin-session=" + TestAdminAuthenticator.VIEWER_SESSION_ID)
							.GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(403, auditApi.statusCode());
			HttpResponse<String> settingsApi = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/settings"))
							.header("Cookie", "baseline-admin-session=" + TestAdminAuthenticator.VIEWER_SESSION_ID)
							.GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(403, settingsApi.statusCode());

			HttpResponse<String> trafficPage = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/traffic"))
							.header("Cookie", "baseline-admin-session=" + TestAdminAuthenticator.VIEWER_SESSION_ID)
							.GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(302, trafficPage.statusCode());
			assertEquals("/overview", trafficPage.headers().firstValue("Location").orElseThrow());

			HttpResponse<String> action = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/action"))
							.header("Cookie", "baseline-admin-session=" + TestAdminAuthenticator.VIEWER_SESSION_ID)
							.header("Origin", baseUri.toString())
							.header("X-CSRF-Token", TestAdminAuthenticator.CSRF_TOKEN)
							.header("Content-Type", "application/json")
							.POST(HttpRequest.BodyPublishers.ofString(
									"{\"action\":\"account.create\",\"fields\":{\"nickname\":\"Alice\"}}"))
							.build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(403, action.statusCode());
			assertEquals(0, performedActions.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-021")
	void doesNotSubscribeViewerSessionsToRelayTraffic() throws Exception {
		AtomicInteger relayListenerRegistrations = new AtomicInteger();
		try (AdminPanel panel = newPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				serviceTrackingRelayListeners(relayListenerRegistrations),
				new TestAdminAuthenticator(false, false, true))) {
			panel.start();
			URI eventsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/events");
			HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(eventsUri)
							.header("Cookie", "baseline-admin-session=" + TestAdminAuthenticator.VIEWER_SESSION_ID)
							.GET().build(), HttpResponse.BodyHandlers.ofInputStream());

			assertEquals(200, response.statusCode());
			try (InputStream eventStream = response.body()) {
				assertEquals("{}", readNamedEventData(eventStream, "overview"));
				assertEquals(0, relayListenerRegistrations.get());
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-022")
	void loopbackViewerEventStreamOmitsRelayTraffic() throws Exception {
		AtomicInteger relayListenerRegistrations = new AtomicInteger();
		try (AdminPanel panel = newPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				serviceTrackingRelayListeners(relayListenerRegistrations), null)) {
			panel.start();
			URI eventsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/events?viewer=true");
			HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(eventsUri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());

			assertEquals(200, response.statusCode());
			try (InputStream eventStream = response.body()) {
				assertEquals("{}", readNamedEventData(eventStream, "overview"));
				assertEquals(0, relayListenerRegistrations.get());
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-016")
	void requiresAnAuthenticatedSessionForPanelAssetsApisAndEventStreams() throws Exception {
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService(),
				new TestAdminAuthenticator(false))) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());

			HttpResponse<String> dashboard = client.send(
					HttpRequest.newBuilder(baseUri).GET().build(), HttpResponse.BodyHandlers.ofString());
			HttpResponse<String> overview = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/overview")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			HttpResponse<String> events = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/events")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			HttpResponse<String> stylesheet = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/app.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			HttpResponse<String> health = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/health/live")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			HttpResponse<String> login = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/auth/login")).GET().build(),
					HttpResponse.BodyHandlers.ofString());

			assertEquals(302, dashboard.statusCode());
			assertEquals("/auth/login", dashboard.headers().firstValue("Location").orElseThrow());
			assertEquals(401, overview.statusCode());
			assertEquals(401, events.statusCode());
			assertEquals(302, stylesheet.statusCode());
			assertEquals(200, health.statusCode());
			assertEquals("https://identity.example.test/authorize?state=" + TestAdminAuthenticator.OIDC_STATE,
					login.headers().firstValue("Location").orElseThrow());
			String oidcStateCookie = login.headers().firstValue("Set-Cookie").orElseThrow();
			assertTrue(oidcStateCookie.contains("HttpOnly"));
			assertTrue(oidcStateCookie.contains("SameSite=Lax"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-017")
	void completesLoginSetsSecureSessionCookieAndInvalidatesItOnCsrfProtectedLogout() throws Exception {
		TestAdminAuthenticator authenticator = new TestAdminAuthenticator(false, true);
		try (AdminPanel panel = newPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				emptyAdminPanelService(), authenticator)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());
			HttpResponse<String> signIn = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/auth/login")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			String oidcStateCookie = signIn.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
			HttpResponse<String> callbackWithoutStateCookie = client.send(
					HttpRequest.newBuilder(baseUri.resolve(
							"/auth/callback?code=login-code&state=" + TestAdminAuthenticator.OIDC_STATE))
							.GET().build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(401, callbackWithoutStateCookie.statusCode());
			HttpResponse<String> callback = client.send(
					HttpRequest.newBuilder(baseUri.resolve(
							"/auth/callback?code=login-code&state=" + TestAdminAuthenticator.OIDC_STATE
								+ "&iss=https%3A%2F%2Fidentity.example.test&session_state=provider-session"
								+ "&provider_extension=value"))
							.header("Cookie", oidcStateCookie)
							.GET().build(), HttpResponse.BodyHandlers.ofString());

			assertEquals(302, callback.statusCode());
			assertEquals("/", callback.headers().firstValue("Location").orElseThrow());
			String sessionCookie = callback.headers().allValues("Set-Cookie").stream()
					.filter(cookie -> cookie.startsWith("baseline-admin-session="))
					.findFirst().orElseThrow();
			assertTrue(sessionCookie.contains("HttpOnly"));
			assertTrue(sessionCookie.contains("SameSite=Lax"));
			assertTrue(sessionCookie.contains("Secure"));
			String cookieValue = "baseline-admin-session=" + TestAdminAuthenticator.SESSION_ID;
			HttpResponse<String> logoutWithoutCsrf = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/auth/logout"))
							.header("Cookie", cookieValue)
							.header("Origin", "https://127.0.0.1:" + panel.port())
							.POST(HttpRequest.BodyPublishers.noBody()).build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(403, logoutWithoutCsrf.statusCode());

			HttpResponse<String> overview = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/overview")).header("Cookie", cookieValue).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, overview.statusCode());

			HttpResponse<String> logout = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/auth/logout"))
							.header("Cookie", cookieValue)
							.header("Origin", "https://127.0.0.1:" + panel.port())
							.header("X-CSRF-Token", TestAdminAuthenticator.CSRF_TOKEN)
							.POST(HttpRequest.BodyPublishers.noBody()).build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(204, logout.statusCode());
			assertTrue(logout.headers().firstValue("Set-Cookie").orElseThrow().contains("Max-Age=0"));

			HttpResponse<String> expiredSession = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/overview")).header("Cookie", cookieValue).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(401, expiredSession.statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-018")
	void rejectsAuthorizationCallbacksFromAnUnexpectedIssuer() throws Exception {
		try (AdminPanel panel = newPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				emptyAdminPanelService(), new TestAdminAuthenticator(false, true))) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());
			HttpResponse<String> signIn = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/auth/login")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			String oidcStateCookie = signIn.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
			HttpResponse<String> callback = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/auth/callback?code=login-code&state="
							+ TestAdminAuthenticator.OIDC_STATE + "&iss=https%3A%2F%2Fattacker.example"))
							.header("Cookie", oidcStateCookie)
							.GET().build(), HttpResponse.BodyHandlers.ofString());

			assertEquals(401, callback.statusCode());
			assertTrue(callback.headers().allValues("Set-Cookie").stream()
					.noneMatch(cookie -> cookie.startsWith("baseline-admin-session=")));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-009")
	void acceptsSameOriginActionsThroughPublishedPortMappings() throws Exception {
		AtomicInteger performedActions = new AtomicInteger();
		String[] operatorIdentity = new String[1];
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "performed";
			}

			@Override
			public String perform(String action, JsonObject fields, String sourceAddress, String operator) {
				performedActions.incrementAndGet();
				operatorIdentity[0] = operator;
				return "performed";
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			String authority = "127.0.0.1:8080";
			String responseLine = sendActionWithHeaders(panel.port(), authority, "http://" + authority);

			assertTrue(responseLine.contains(" 200 "), responseLine);
			assertEquals(1, performedActions.get());
			assertEquals("test-operator-subject", operatorIdentity[0]);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-015")
	void acceptsPublicHttpsOriginActionsForwardedByAReverseProxy() throws Exception {
		AtomicInteger performedActions = new AtomicInteger();
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				performedActions.incrementAndGet();
				return "performed";
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service,
				new TestAdminAuthenticator(true, true))) {
			panel.start();
			String hostname = "admin.example.com";
			String responseLine = sendActionWithHeaders(panel.port(), hostname, "https://" + hostname);

			assertTrue(responseLine.contains(" 200 "), responseLine);
			assertEquals(1, performedActions.get());
			String wrongSchemeResponse = sendActionWithHeaders(panel.port(), hostname, "http://" + hostname);
			assertTrue(wrongSchemeResponse.contains(" 403 "), wrongSchemeResponse);
			assertEquals(1, performedActions.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-003")
	void rejectsNonJsonActionRequests() throws Exception {
		try (AdminPanel panel = newPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
				emptyAdminPanelService())) {
			panel.start();
			URI actionUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/action");
			HttpResponse<String> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(actionUri)
							.header("Content-Type", "text/plain")
							.header("Origin", "http://127.0.0.1:" + panel.port())
							.header("X-CSRF-Token", TestAdminAuthenticator.CSRF_TOKEN)
							.POST(HttpRequest.BodyPublishers.ofString("account.create"))
							.build(), HttpResponse.BodyHandlers.ofString());
			assertEquals(415, response.statusCode());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-006")
	void rejectsActionRequestsFromForeignOrigins() throws Exception {
		AtomicInteger performedActions = new AtomicInteger();
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				performedActions.incrementAndGet();
				return "performed";
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			URI actionUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/action");
			HttpResponse<String> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(actionUri)
							.header("Content-Type", "application/json")
							.header("Origin", "http://attacker.example")
							.POST(HttpRequest.BodyPublishers.ofString("{\"action\":\"test\"}"))
							.build(), HttpResponse.BodyHandlers.ofString());

			assertEquals(403, response.statusCode());
			assertEquals(0, performedActions.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-007")
	void rejectsActionRequestsWithMismatchedHostHeaders() throws Exception {
		AtomicInteger performedActions = new AtomicInteger();
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				performedActions.incrementAndGet();
				return "performed";
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			String authority = "admin.example.com";
			String responseLine = sendActionWithHeaders(panel.port(), authority, "https://attacker.example");

			assertTrue(responseLine.contains(" 403 "), responseLine);
			assertEquals(0, performedActions.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-004")
	void streamsInitialAndChangedOverviewSnapshots() throws Exception {
		AtomicInteger revision = new AtomicInteger();
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				JsonObject response = new JsonObject();
				response.addProperty("revision", revision.incrementAndGet());
				return response;
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}
		};
		try (AdminPanel panel = newPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			URI eventsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/events");
			HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(eventsUri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
			assertEquals(200, response.statusCode());
			assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("text/event-stream"));
			try (InputStream eventStream = response.body()) {
				CompletableFuture<List<String>> snapshots = CompletableFuture.supplyAsync(
						() -> readOverviewEventData(eventStream, 2));
				List<String> eventData = snapshots.get(5, TimeUnit.SECONDS);
				assertEquals(2, eventData.size());
				assertEquals(1, JsonParser.parseString(eventData.get(0)).getAsJsonObject()
						.get("revision").getAsInt());
				assertEquals(2, JsonParser.parseString(eventData.get(1)).getAsJsonObject()
						.get("revision").getAsInt());
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-006")
	void streamsRelayTrafficEventsToConnectedAdminPanels() throws Exception {
		CountDownLatch subscribed = new CountDownLatch(1);
		AtomicReference<Consumer<JsonObject>> listener = new AtomicReference<>();
		AdminPanelService service = new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}

			@Override
			public void addRelayTrafficListener(Consumer<JsonObject> trafficListener) {
				listener.set(trafficListener);
				subscribed.countDown();
			}
		};
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			URI eventsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/events");
			HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(eventsUri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
			assertEquals(200, response.statusCode());
			try (InputStream eventStream = response.body()) {
				CompletableFuture<String> trafficEvent = CompletableFuture.supplyAsync(
						() -> readNamedEventData(eventStream, "relay-traffic"));
				assertTrue(subscribed.await(2, TimeUnit.SECONDS));
				JsonObject message = new JsonObject();
				message.addProperty("timestamp", "2026-12-12T18:05:00Z");
				message.addProperty("direction", "inbound");
				message.addProperty("source", "Survival (survival)");
				message.addProperty("type", "MESSAGE");
				message.add("data", JsonParser.parseString("{\"message\":\"hello\"}"));
				listener.get().accept(message);
				String eventData = trafficEvent.get(2, TimeUnit.SECONDS);
				assertEquals("MESSAGE", JsonParser.parseString(eventData).getAsJsonObject()
						.get("type").getAsString());
				assertEquals("hello", JsonParser.parseString(eventData).getAsJsonObject()
						.getAsJsonObject("data").get("message").getAsString());
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-005")
	void rejectsEventStreamsWhenSubscriberLimitIsReached() throws Exception {
		try (AdminPanel panel = newPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyAdminPanelService())) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI eventsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/events");
			List<InputStream> eventStreams = new ArrayList<>();
			try {
				for (int streamIndex = 0; streamIndex < AdminPanel.MAX_EVENT_STREAMS; streamIndex++) {
					HttpResponse<InputStream> response = client.send(
							HttpRequest.newBuilder(eventsUri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
					assertEquals(200, response.statusCode());
					eventStreams.add(response.body());
				}

				HttpResponse<InputStream> rejectedResponse = client.send(
						HttpRequest.newBuilder(eventsUri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
				try (InputStream responseBody = rejectedResponse.body()) {
					assertEquals(503, rejectedResponse.statusCode());
				}
			} finally {
				for (InputStream eventStream : eventStreams) {
					eventStream.close();
				}
			}
		}
	}

	private static Map<String, String> fetchJavaScriptModules(HttpClient client, URI baseUri) throws Exception {
		Map<String, String> scripts = new LinkedHashMap<>();
		for (String moduleName : List.of("app.js", "audit_log.js", "player_stats.js", "date-range-filter.js", "state.js", "dom.js", "theme.js", "table-search.js",
				"users.js", "links.js", "servers.js", "channels.js", "roles.js", "server-scopes.js", "mappings.js", "overview.js", "actions.js",
				"relay_traffic.js", "world_map.js", "resource-drafts.js", "viewer-mode.js", "server-startup.js")) {
			HttpResponse<String> script = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/js/" + moduleName)).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, script.statusCode(), moduleName);
			assertEquals("text/javascript; charset=utf-8",
					script.headers().firstValue("Content-Type").orElseThrow(), moduleName);
			scripts.put(moduleName, script.body());
		}
		return scripts;
	}

	private static List<String> readOverviewEventData(InputStream eventStream, int expectedCount) {
		BufferedReader reader = new BufferedReader(new InputStreamReader(eventStream, StandardCharsets.UTF_8));
		List<String> eventData = new ArrayList<>();
		try {
			boolean overviewEvent = false;
			while (eventData.size() < expectedCount) {
				String line = reader.readLine();
				if (line == null) break;
				if (line.equals("event: overview")) {
					overviewEvent = true;
				} else if (line.startsWith("event: ") || line.isEmpty()) {
					overviewEvent = false;
				} else if (overviewEvent && line.startsWith("data: ")) {
					eventData.add(line.substring("data: ".length()));
				}
			}
			return eventData;
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static String readNamedEventData(InputStream eventStream, String expectedEventName) {
		BufferedReader reader = new BufferedReader(new InputStreamReader(eventStream, StandardCharsets.UTF_8));
		try {
			boolean matchingEvent = false;
			String line;
			while ((line = reader.readLine()) != null) {
				if (line.equals("event: " + expectedEventName)) {
					matchingEvent = true;
				} else if (matchingEvent && line.startsWith("data: ")) {
					return line.substring("data: ".length());
				} else if (line.isEmpty()) {
					matchingEvent = false;
				}
			}
			throw new IllegalStateException("Event stream closed before " + expectedEventName + " arrived");
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static String sendActionWithHeaders(int port, String host, String origin) throws IOException {
		String body = "{\"action\":\"test\"}";
		byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
		try (Socket socket = new Socket("127.0.0.1", port)) {
			socket.setSoTimeout(2_000);
			String requestHeaders = "POST /api/action HTTP/1.1\r\n"
					+ "Host: " + host + "\r\n"
					+ "Origin: " + origin + "\r\n"
					+ "Cookie: baseline-admin-session=" + TestAdminAuthenticator.SESSION_ID + "\r\n"
					+ "X-CSRF-Token: " + TestAdminAuthenticator.CSRF_TOKEN + "\r\n"
					+ "Content-Type: application/json\r\n"
					+ "Content-Length: " + bodyBytes.length + "\r\n"
					+ "Connection: close\r\n\r\n";
			socket.getOutputStream().write(requestHeaders.getBytes(StandardCharsets.US_ASCII));
			socket.getOutputStream().write(bodyBytes);
			socket.getOutputStream().flush();
			return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
					.readLine();
		}
	}

	private static AdminPanel newPanel(InetSocketAddress address, AdminPanelService service) throws IOException {
		return newPanel(address, service, new TestAdminAuthenticator());
	}

	private static AdminPanel newPanel(
			InetSocketAddress address, AdminPanelService service, AdminAuthenticator authenticator) throws IOException {
		return new AdminPanel(address, service, authenticator);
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

	private static AdminPanelService serviceTrackingRelayListeners(AtomicInteger relayListenerRegistrations) {
		return new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public void addRelayTrafficListener(Consumer<JsonObject> listener) {
				relayListenerRegistrations.incrementAndGet();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "";
			}
		};
	}
}