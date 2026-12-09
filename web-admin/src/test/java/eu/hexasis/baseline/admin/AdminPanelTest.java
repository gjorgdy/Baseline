package eu.hexasis.baseline.admin;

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
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
			assertTrue(page.body().contains("data-action=\"event.broadcast\"><label>Event type"));
			assertTrue(page.body().contains("<select name=\"channel\" required><option value=\"global\">global</option></select>"));
			assertFalse(page.body().contains("name=\"channel\" value=\"global\" list=\"chat-channel-options\""));
			assertFalse(page.body().contains("name=\"target\""));
			assertFalse(page.body().contains("class=\"eyebrow\""));
			assertFalse(page.body().contains("<p class=\"muted\">"));
			assertTrue(page.body().contains("<th>Parent role</th>"));
			assertFalse(page.body().contains("<th>Assignments</th>"));
			assertFalse(page.body().contains("<th>Discord mapping</th>"));
			assertFalse(page.body().contains("Parent role actions"));
			assertFalse(page.body().contains("data-action=\"discord.role.parent\""));
			assertTrue(page.body().contains("id=\"role-hierarchy\""));
			assertTrue(page.body().contains("<h2>Role tree</h2>"));
			assertFalse(page.body().contains("role-hierarchy-layout"));
			assertFalse(page.body().contains("name=\"childRole\""));
			assertTrue(page.body().contains("<th>Profile picture URL</th>"));
			assertTrue(page.body().contains("data-view-target=\"accounts\""));
			assertTrue(page.body().contains("data-view-target=\"links\""));
			assertTrue(page.body().contains("id=\"view-links\""));
			assertEquals(4, page.body().split("<table class=\"account-identity-table\">", -1).length - 1);
			assertTrue(page.body().contains("<th>Baseline account</th><th>Nickname</th><th>Discord user ID</th><th>Actions</th>"));
			assertTrue(page.body().contains("<th>Baseline account</th><th>Nickname</th><th>Minecraft username</th><th>Minecraft UUID</th><th>Actions</th>"));
			assertTrue(page.body().contains("<th>Baseline account</th><th>Nickname</th><th>Hytale username</th><th>Hytale UUID</th><th>Actions</th>"));
			assertTrue(page.body().contains("id=\"hytale-account-links\""));
			assertTrue(page.body().contains("Hytale links will be available in a future implementation."));
			assertTrue(page.body().contains("id=\"discord-account-links\""));
			assertTrue(page.body().contains("id=\"minecraft-account-links\""));
			assertTrue(page.body().contains("id=\"account-link-count\""));
			assertTrue(page.body().contains("data-create-resource=\"account-link-discord\">Create link</button>"));
			assertTrue(page.body().contains("data-create-resource=\"account-link-minecraft\">Create link</button>"));
			assertFalse(page.body().contains("id=\"account-link-draft-form\""));
			assertTrue(page.body().contains("id=\"discord-mapping-count\""));
			assertFalse(page.body().contains("Connect Discord resources"));
			assertFalse(page.body().contains("data-action=\"discord.account.link\""));
			assertTrue(page.body().contains("id=\"account-detail\""));
			assertTrue(page.body().contains("data-create-resource=\"account\""));
			assertTrue(page.body().contains("data-create-resource=\"server\""));
			assertTrue(page.body().contains("data-create-resource=\"role\""));
			assertTrue(page.body().contains("data-create-resource=\"channel-mapping\""));
			assertTrue(page.body().contains("data-create-resource=\"role-mapping\""));
			assertFalse(page.body().contains("id=\"account-create-form\""));
			assertFalse(page.body().contains("id=\"server-register-form\""));
			assertFalse(page.body().contains("id=\"role-define-form\""));
			assertFalse(page.body().contains("data-action=\"role.grant\""));
			assertFalse(page.body().contains("data-action=\"role.revoke\""));
			assertFalse(page.body().contains("id=\"channel-link-form\""));
			assertFalse(page.body().contains("id=\"role-link-form\""));
			assertTrue(page.body().contains("id=\"association-dialog\""));
			assertTrue(page.body().contains("id=\"server-token-dialog\""));
			assertTrue(page.body().contains("id=\"channel-mappings\""));
			assertTrue(page.body().contains("id=\"theme-select\""));
			assertTrue(page.body().contains("id=\"connection-status\""));
			assertTrue(page.body().contains("id=\"action-log\""));
			assertTrue(page.body().contains("Recent actions"));
			assertTrue(page.body().indexOf("id=\"action-log\"") < page.body().indexOf("<main>"));
			assertFalse(page.body().contains("Latest operation"));
			assertFalse(page.body().contains("id=\"action-output\""));
			assertFalse(page.body().contains("id=\"refresh\""));
			assertTrue(page.body().contains("<option value=\"blade-runner\">Blade Runner</option>"));
			assertTrue(page.body().contains("<option value=\"minecraft\">Minecraft</option>"));
			assertTrue(page.body().contains("<option value=\"hytale\">Hytale</option>"));
			assertTrue(page.body().contains("<option value=\"cyberpunk-2077\">Cyberpunk 2077</option>"));
			assertTrue(page.body().contains("<option value=\"nineties\">90s Minimal</option>"));
			assertTrue(page.body().contains("<link id=\"theme-stylesheet\" rel=\"stylesheet\" href=\"/clean-dark.css\">"));
			assertTrue(page.body().contains("<option value=\"clean\">Clean Light</option>"));
			assertTrue(page.body().contains("<option value=\"clean-dark\">Clean Dark</option>"));
			assertTrue(page.body().contains("<option value=\"amoled\">AMOLED</option>"));
			assertTrue(page.body().contains("<option value=\"liquid-ass\">Liquid Ass</option>"));
			assertTrue(page.body().contains("<option value=\"future-aero\">Future Aero</option>"));
			assertTrue(page.body().contains("<option value=\"ice-cubes\">Ice Cubes</option>"));
			assertFalse(page.body().contains("class=\"admin-actions\""));
			assertEquals("DENY", page.headers().firstValue("X-Frame-Options").orElseThrow());

			HttpResponse<String> script = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/app.js")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, script.statusCode());
			assertTrue(script.body().contains("account.delete"));
			assertTrue(script.body().contains("server.delete"));
			assertTrue(script.body().contains("role.delete"));
			assertTrue(script.body().contains("data.discordChannels.length + data.discordRoles.length"));
			assertTrue(script.body().contains("function renderAccountLinks(data)"));
			assertTrue(script.body().contains("function renderPlatformAccountLinks(container, accounts, platform)"));
			assertTrue(script.body().contains("account.nickname || \"—\""));
			assertTrue(script.body().contains("const identityCell = node(\"td\", \"account-link-id-cell\");"));
			assertTrue(script.body().contains("identityCell.append(node(\"span\", \"identity\", link.externalId));"));
			assertFalse(script.body().contains("node(\"td\", \"identity\", link.externalId)"));
			assertTrue(script.body().contains("const actionGroup = node(\"div\", \"resource-actions\");"));
			assertFalse(script.body().contains("node(\"td\", \"resource-actions\")"));
			assertFalse(script.body().contains("node(\"td\", \"server-actions\")"));
			assertTrue(script.body().contains("const actionGroup = node(\"div\", \"server-actions\");"));
			assertTrue(script.body().contains("actionGroup.append(recordActionButton(\"Unlink\", \"account.unlink\", {"));
			assertTrue(script.body().contains("total + account.links.length"));
			assertTrue(script.body().contains("function createAccountLinkDraftRow(accounts, platform)"));
			assertTrue(script.body().contains("resourceEditForm(\"account.link\", { platform })"));
			assertTrue(script.body().contains("platform === \"discord\" ? \"[0-9]{1,24}\""));
			assertTrue(script.body().contains(": \"[0-9a-fA-F]{8}-"));
			assertTrue(script.body().contains("function updateMinecraftLinkRequirements(usernameInput, uuidInput)"));
			assertTrue(script.body().contains("action = \"account.linkUsername\""));
			assertTrue(script.body().contains("accountId: account.id, platform, externalId: link.externalId"));
			assertTrue(script.body().contains("`Remove the mapping for ${mapping[sourceKey]}?`, \"quiet-button small-button\""));
			assertTrue(script.body().contains("window.confirm(confirmation)"));
			assertTrue(script.body().contains("const themeCookieName = \"baseline-admin-theme\";"));
			assertTrue(script.body().contains("document.cookie"));
			assertTrue(script.body().contains("Max-Age=31536000; Path=/; SameSite=Lax"));
			assertFalse(script.body().contains("localStorage"));
			assertTrue(script.body().contains("/${selectedTheme}.css"));
			assertTrue(script.body().contains("const supportedThemes = new Set("));
			assertTrue(script.body().contains("const defaultTheme = \"clean-dark\";"));
			assertTrue(script.body().contains("\"nineties\", \"clean\", \"liquid-ass\", \"future-aero\", \"ice-cubes\", \"amoled\", \"hytale\"]"));
			assertTrue(script.body().contains("const supportedThemes = new Set([defaultTheme, \"blade-runner\""));
			assertTrue(script.body().contains("supportedThemes.has(savedTheme)"));
			assertTrue(script.body().contains("const maxActionLogEntries = 5;"));
			assertTrue(script.body().contains("renderRoleHierarchy(roles, data.roleParents || [])"));
			assertTrue(script.body().contains("function renderRoleHierarchy(roles, relations)"));
			assertTrue(script.body().contains("while (pendingRoles.length)"));
			assertTrue(script.body().contains("addActionLogEntry(action, \"Applying changes…\", \"pending\")"));
			assertTrue(script.body().contains("new EventSource(\"/api/events\")"));
			assertTrue(script.body().contains("events.addEventListener(\"overview\""));
			assertTrue(script.body().contains("resourceEditForm(\"server.update\""));
			assertTrue(script.body().contains("resourceEditForm(\"role.update\""));
			assertTrue(script.body().contains("resourceEditSelect(editForm.id, \"parentRole\""));
			assertFalse(script.body().contains("node(\"td\", \"muted\", \"Not linked\")"));
			assertFalse(script.body().contains("role.discordId"));
			assertTrue(script.body().contains("node(\"span\", \"role-tree-assignment-count\""));
			assertTrue(script.body().contains("noneOption.textContent = \"None\";"));
			assertFalse(script.body().contains("let selectedRole = null;"));
			assertFalse(script.body().contains("data-role-reference"));
			assertFalse(script.body().contains("discord.role.parentUnlink"));
			assertTrue(script.body().contains("resourceEditForm(\"account.nickname\""));
			assertTrue(script.body().contains("resourceEditInput(editForm.id, \"profilePictureUrl\""));
			assertTrue(script.body().contains("openAssociationDialog"));
			assertTrue(script.body().contains("options: overviewData.roles || []"));
			assertTrue(script.body().contains("form.dataset.roleSelection = \"true\""));
			assertTrue(script.body().contains("fields.roleId = fields.roleReference.slice(separator + 1)"));
			assertFalse(script.body().contains("node(\"span\", \"muted\", \"None\")"));
			assertTrue(script.body().contains("createActionForm(\"account.merge\""));
			assertFalse(script.body().contains("recordActionButton(\"Show account report\""));
			assertTrue(script.body().contains("recordActionButton(\"Reset token\", \"server.token\""));
			assertTrue(script.body().contains("Token reset. Save the new credential from the dialog."));
			assertTrue(script.body().contains("resourceEditForm(\"account.create\", {})"));
			assertTrue(script.body().contains("resourceEditInput(editForm.id, destinationKey"));
			assertTrue(script.body().contains("form.dataset.emptyAction"));
			assertTrue(script.body().contains(
					"const connectedServerNames = connectedServers.map(server => server.name);"));
			assertTrue(script.body().contains("const connectedServers = data.servers.filter(server => server.online);"));
			assertTrue(script.body().contains("connectedServerIds.flatMap(serverId => [serverId"));
			assertTrue(script.body().contains("action === \"chat.say\" ? \"Message sent\""));
			assertTrue(script.body().contains("action === \"event.broadcast\" ? \"Event sent\""));
			assertTrue(script.body().contains("populateSelectOptions(\"#view-operations select[name=channel]\""));
			assertFalse(script.body().contains("data-account-tab"));

			HttpResponse<String> styles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/app.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, styles.statusCode());
			assertTrue(styles.body().contains("table.account-identity-table { table-layout: auto; }"));
			assertTrue(styles.body().contains("table.account-identity-table th:nth-child(1), table.account-identity-table td:nth-child(1) { width: 180px; }"));
			assertTrue(styles.body().contains("table.account-identity-table th:nth-child(2), table.account-identity-table td:nth-child(2) { width: 150px; }"));
			assertTrue(styles.body().contains(".account-link-id-cell { vertical-align: middle; }"));
			assertTrue(styles.body().contains("td { padding: 11px 8px; border-bottom: 1px solid var(--table-rule); vertical-align: top; }"));
			assertFalse(styles.body().contains("minecraft-theme"));
			assertTrue(styles.body().contains(".topbar { position: sticky; top: 0;"));
			assertTrue(styles.body().contains(".action-log {"));
			assertTrue(styles.body().contains(".role-tree-children {"));
			assertTrue(styles.body().contains(".resource-actions, .server-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }"));
			assertFalse(styles.body().contains(".role-hierarchy-layout {"));
			assertTrue(styles.body().contains("body::before { z-index: var(--overlay-z-index, 20);"));

			HttpResponse<String> bladeRunnerStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/blade-runner.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, bladeRunnerStyles.statusCode());
			assertTrue(bladeRunnerStyles.body().contains("--accent: #a5e3d2"));
			assertFalse(bladeRunnerStyles.body().contains("--overlay-z-index: 0"));

			HttpResponse<String> minecraftStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/minecraft.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, minecraftStyles.statusCode());
			assertTrue(minecraftStyles.body().contains("--accent: #ffca28"));
			assertTrue(minecraftStyles.body().contains("--background: #191817"));
			assertTrue(minecraftStyles.body().contains("--overlay-z-index: 0"));
			assertTrue(minecraftStyles.body().contains("Minecraft Ten"));

			HttpResponse<String> hytaleStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/hytale.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, hytaleStyles.statusCode());
			assertTrue(hytaleStyles.body().contains("@import url(\"/clean-dark.css\")"));
			assertTrue(hytaleStyles.body().contains("--background: #162039"));
			assertTrue(hytaleStyles.body().contains("--accent: #d29f32"));
			assertTrue(hytaleStyles.body().contains("--accent-strong: #fa9b36"));

			HttpResponse<String> cyberpunkStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/cyberpunk-2077.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, cyberpunkStyles.statusCode());
			assertTrue(cyberpunkStyles.body().contains("--accent: #00eaff"));
			assertTrue(cyberpunkStyles.body().contains("--hud-red: #ff4938"));
			assertTrue(cyberpunkStyles.body().contains("radial-gradient(circle at 55% 43%"));
			assertTrue(cyberpunkStyles.body().contains(".nav-button.active { border-left-color: var(--hud-red)"));

			HttpResponse<String> ninetiesStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/nineties.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, ninetiesStyles.statusCode());
			assertTrue(ninetiesStyles.body().contains("--background: #c0c0c0"));
			assertTrue(ninetiesStyles.body().contains("--accent: #000080"));
			assertTrue(ninetiesStyles.body().contains("font-family: \"MS Sans Serif\""));

			HttpResponse<String> cleanStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/clean.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, cleanStyles.statusCode());
			assertTrue(cleanStyles.body().contains("color-scheme: light"));
			assertTrue(cleanStyles.body().contains("--text: #1d2939"));
			assertTrue(cleanStyles.body().contains("font-size: 14px"));
			assertTrue(cleanStyles.body().contains("--overlay-opacity: 0"));

			HttpResponse<String> cleanDarkStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/clean-dark.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, cleanDarkStyles.statusCode());
			assertTrue(cleanDarkStyles.body().contains("@import url(\"/clean.css\")"));
			assertTrue(cleanDarkStyles.body().contains("color-scheme: dark"));
			assertTrue(cleanDarkStyles.body().contains("--background: #101828"));
			assertTrue(cleanDarkStyles.body().contains("--text: #f2f4f7"));

			HttpResponse<String> amoledStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/amoled.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, amoledStyles.statusCode());
			assertTrue(amoledStyles.body().contains("@import url(\"/clean-dark.css\")"));
			assertTrue(amoledStyles.body().contains("--background: #000000"));
			assertTrue(amoledStyles.body().contains("--surface: #08090b"));
			assertTrue(amoledStyles.body().contains("--text: #f4f6f8"));
			assertTrue(amoledStyles.body().contains("--accent: #66e3ff"));

			HttpResponse<String> liquidAssStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/liquid-ass.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, liquidAssStyles.statusCode());
			assertTrue(liquidAssStyles.body().contains("--accent: #c7ff43"));
			assertTrue(liquidAssStyles.body().contains("--page-background: radial-gradient"));
			assertTrue(liquidAssStyles.body().contains("backdrop-filter: blur(18px) saturate(1.35)"));

			HttpResponse<String> futureAeroStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/future-aero.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, futureAeroStyles.statusCode());
			assertTrue(futureAeroStyles.body().contains("--accent: #6ee7ff"));
			assertTrue(futureAeroStyles.body().contains("--page-background: radial-gradient"));
			assertTrue(futureAeroStyles.body().contains("backdrop-filter: blur(20px) saturate(1.45)"));

			HttpResponse<String> iceCubesStyles = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/ice-cubes.css")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, iceCubesStyles.statusCode());
			assertTrue(iceCubesStyles.body().contains("--accent: #087f9d"));
			assertTrue(iceCubesStyles.body().contains("--ice-mint: #b8ead8"));
			assertTrue(iceCubesStyles.body().contains("--ice-lilac: #cbbaff"));
			assertTrue(iceCubesStyles.body().contains("--ice-rose: #f2cbe1"));
			assertTrue(iceCubesStyles.body().contains("--page-background: radial-gradient"));
			assertTrue(iceCubesStyles.body().contains("backdrop-filter: blur(18px) saturate(1.35)"));

			HttpResponse<String> overview = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/overview")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, overview.statusCode());
			assertTrue(JsonParser.parseString(overview.body()).getAsJsonObject().get("ready").getAsBoolean());

			HttpResponse<String> action = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/api/action"))
							.header("Content-Type", "application/json")
							.header("Origin", baseUri.getScheme() + "://" + baseUri.getAuthority())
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
			URI actionUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/action");
			HttpResponse<String> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(actionUri)
							.header("Content-Type", "text/plain")
							.header("Origin", "http://127.0.0.1:" + panel.port())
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
		try (AdminPanel panel = new AdminPanel(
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
	void rejectsActionRequestsWithUntrustedHostHeaders() throws Exception {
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
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			String authority = "attacker.example:" + panel.port();
			String responseLine = sendActionWithHeaders(panel.port(), authority, "http://" + authority);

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
		try (AdminPanel panel = new AdminPanel(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), service)) {
			panel.start();
			URI eventsUri = URI.create("http://127.0.0.1:" + panel.port() + "/api/events");
			HttpResponse<InputStream> response = HttpClient.newHttpClient().send(
					HttpRequest.newBuilder(eventsUri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
			assertEquals(200, response.statusCode());
			assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("text/event-stream"));
			try (InputStream eventStream = response.body()) {
				CompletableFuture<List<String>> snapshots = CompletableFuture.supplyAsync(
						() -> readEventData(eventStream, 2));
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
	@Tag("TestID=VCS-UT-WEB-005")
	void rejectsEventStreamsWhenSubscriberLimitIsReached() throws Exception {
		try (AdminPanel panel = new AdminPanel(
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

	private static List<String> readEventData(InputStream eventStream, int expectedCount) {
		BufferedReader reader = new BufferedReader(new InputStreamReader(eventStream, StandardCharsets.UTF_8));
		List<String> eventData = new ArrayList<>();
		try {
			while (eventData.size() < expectedCount) {
				String line = reader.readLine();
				if (line == null) break;
				if (line.startsWith("data: ")) eventData.add(line.substring("data: ".length()));
			}
			return eventData;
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