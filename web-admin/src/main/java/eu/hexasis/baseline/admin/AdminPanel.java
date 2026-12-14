package eu.hexasis.baseline.admin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Hosts the local web admin panel and its same-origin JSON API. */
public final class AdminPanel implements AutoCloseable {
	private static final int MAX_REQUEST_BYTES = 16 * 1024;
	static final int MAX_EVENT_STREAMS = 16;
	private static final long OVERVIEW_POLL_INTERVAL_MILLIS = 1_000;
	private static final long STREAM_KEEP_ALIVE_INTERVAL_MILLIS = 15_000;
	private static final int MAX_PENDING_RELAY_TRAFFIC_EVENTS = 128;
	private static final String RESOURCE_ROOT = "/eu/hexasis/baseline/admin/";
	private final HttpServer server;
	private final AdminPanelService service;
	private final ExecutorService executor;
	private final ExecutorService eventStreamExecutor;
	private final Semaphore eventStreamPermits = new Semaphore(MAX_EVENT_STREAMS);

	/**
	 * Creates an admin panel HTTP server bound to a loopback or any-local address.
	 *
	 * @param address loopback address or any-local address and HTTP port
	 * @param service service that supplies panel data and operations
	 * @throws IOException if the HTTP server cannot bind to the address
	 * @throws IllegalArgumentException if the address is neither loopback nor any-local
	 */
	public AdminPanel(InetSocketAddress address, AdminPanelService service) throws IOException {
		if (address == null || address.getAddress() == null
				|| (!address.getAddress().isLoopbackAddress() && !address.getAddress().isAnyLocalAddress())) {
			throw new IllegalArgumentException("The admin panel must bind to a loopback or any-local address");
		}
		if (service == null) {
			throw new IllegalArgumentException("Admin panel service must not be null");
		}
		this.service = service;
		server = HttpServer.create(address, 32);
		executor = Executors.newFixedThreadPool(4, runnable -> {
			Thread thread = new Thread(runnable, "baseline-admin-web");
			thread.setDaemon(true);
			return thread;
		});
		eventStreamExecutor = Executors.newFixedThreadPool(MAX_EVENT_STREAMS, runnable -> {
			Thread thread = new Thread(runnable, "baseline-admin-events");
			thread.setDaemon(true);
			return thread;
		});
		server.setExecutor(executor);
		server.createContext("/", this::handleRequest);
	}

	/** Starts accepting local panel and API requests. */
	public void start() {
		server.start();
	}

	/** Returns the bound port, including the selected port when port zero was requested. */
	public int port() {
		return server.getAddress().getPort();
	}

	@Override
	public void close() {
		server.stop(0);
		executor.shutdownNow();
		eventStreamExecutor.shutdownNow();
	}

	private void handleRequest(HttpExchange exchange) throws IOException {
		addSecurityHeaders(exchange);
		if (exchange.getRequestURI().getPath().equals("/api/events")) {
			serveEvents(exchange);
			return;
		}
		try {
			String path = exchange.getRequestURI().getPath();
			switch (path) {
				case "/health/live" -> serveHealth(exchange, "live", 200);
				case "/health/ready" -> serveReadiness(exchange);
				case "/" -> serveAsset(exchange, "index.html", "text/html; charset=utf-8");
				case "/app.css" -> serveAsset(exchange, "app.css", "text/css; charset=utf-8");
				case "/themes/blade-runner.css" -> serveAsset(exchange, "themes/blade-runner.css", "text/css; charset=utf-8");
				case "/themes/minecraft.css" -> serveAsset(exchange, "themes/minecraft.css", "text/css; charset=utf-8");
				case "/themes/hytale.css" -> serveAsset(exchange, "themes/hytale.css", "text/css; charset=utf-8");
				case "/themes/cyberpunk-2077.css" -> serveAsset(exchange, "themes/cyberpunk-2077.css", "text/css; charset=utf-8");
				case "/themes/nineties.css" -> serveAsset(exchange, "themes/nineties.css", "text/css; charset=utf-8");
				case "/themes/clean.css" -> serveAsset(exchange, "themes/clean.css", "text/css; charset=utf-8");
				case "/themes/clean-dark.css" -> serveAsset(exchange, "themes/clean-dark.css", "text/css; charset=utf-8");
				case "/themes/amoled.css" -> serveAsset(exchange, "themes/amoled.css", "text/css; charset=utf-8");
				case "/themes/liquid-ass.css" -> serveAsset(exchange, "themes/liquid-ass.css", "text/css; charset=utf-8");
				case "/themes/future-aero.css" -> serveAsset(exchange, "themes/future-aero.css", "text/css; charset=utf-8");
				case "/themes/ice-cubes.css" -> serveAsset(exchange, "themes/ice-cubes.css", "text/css; charset=utf-8");
				case "/js/app.js" -> serveAsset(exchange, "js/app.js", "text/javascript; charset=utf-8");
				case "/js/audit.js" -> serveAsset(exchange, "js/audit.js", "text/javascript; charset=utf-8");
				case "/js/statistics.js" -> serveAsset(exchange, "js/statistics.js", "text/javascript; charset=utf-8");
				case "/js/date-range-filter.js" -> serveAsset(exchange, "js/date-range-filter.js", "text/javascript; charset=utf-8");
				case "/js/state.js" -> serveAsset(exchange, "js/state.js", "text/javascript; charset=utf-8");
				case "/js/dom.js" -> serveAsset(exchange, "js/dom.js", "text/javascript; charset=utf-8");
				case "/js/theme.js" -> serveAsset(exchange, "js/theme.js", "text/javascript; charset=utf-8");
				case "/js/table-search.js" -> serveAsset(exchange, "js/table-search.js", "text/javascript; charset=utf-8");
				case "/js/accounts.js" -> serveAsset(exchange, "js/accounts.js", "text/javascript; charset=utf-8");
				case "/js/servers.js" -> serveAsset(exchange, "js/servers.js", "text/javascript; charset=utf-8");
				case "/js/channels.js" -> serveAsset(exchange, "js/channels.js", "text/javascript; charset=utf-8");
				case "/js/roles.js" -> serveAsset(exchange, "js/roles.js", "text/javascript; charset=utf-8");
				case "/js/discord-mappings.js" -> serveAsset(exchange, "js/discord-mappings.js", "text/javascript; charset=utf-8");
				case "/js/overview.js" -> serveAsset(exchange, "js/overview.js", "text/javascript; charset=utf-8");
				case "/js/relay-traffic.js" -> serveAsset(exchange, "js/relay-traffic.js", "text/javascript; charset=utf-8");
				case "/js/world-map.js" -> serveAsset(exchange, "js/world-map.js", "text/javascript; charset=utf-8");
				case "/js/actions.js" -> serveAsset(exchange, "js/actions.js", "text/javascript; charset=utf-8");
				case "/js/resource-drafts.js" -> serveAsset(exchange, "js/resource-drafts.js", "text/javascript; charset=utf-8");
				case "/js/admin-app.js" -> serveAsset(exchange, "js/admin-app.js", "text/javascript; charset=utf-8");
				case "/js/legacy-admin.js" -> serveAsset(exchange, "js/legacy-admin.js", "text/javascript; charset=utf-8");
				case "/api/overview" -> serveOverview(exchange);
				case "/api/settings" -> serveSettings(exchange);
				case "/api/audit" -> serveAuditLog(exchange);
				case "/api/discord-diagnostics" -> serveDiscordDiagnostics(exchange);
				case "/api/discord-deliveries" -> serveWebhookDeliveries(exchange);
				case "/api/statistics" -> servePlayerStatistics(exchange);
				case "/api/geography" -> serveSessionGeography(exchange);
				case "/api/action" -> performAction(exchange);
				default -> sendJson(exchange, 404, error("Not found"));
			}
		} catch (IllegalArgumentException | JsonSyntaxException exception) {
			sendJson(exchange, 400, error(exception.getMessage()));
		} catch (Exception exception) {
			sendJson(exchange, 500, error("Admin operation failed: " + safeMessage(exception)));
		} finally {
			exchange.close();
		}
	}

	private void serveEvents(HttpExchange exchange) throws IOException {
		boolean streamScheduled = false;
		boolean permitAcquired = false;
		try {
			if (!exchange.getRequestMethod().equals("GET")) {
				sendJson(exchange, 405, error("Use GET to receive overview updates"));
				return;
			}
			if (!eventStreamPermits.tryAcquire()) {
				sendJson(exchange, 503, error("The maximum number of event streams is already connected"));
				return;
			}
			permitAcquired = true;
			exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
			exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store");
			exchange.getResponseHeaders().set("X-Accel-Buffering", "no");
			exchange.sendResponseHeaders(200, 0);
			try {
				eventStreamExecutor.execute(() -> streamOverview(exchange));
				streamScheduled = true;
			} catch (RejectedExecutionException ignored) {
				// The panel is shutting down, so the stream cannot be accepted.
			}
		} finally {
			if (!streamScheduled) {
				if (permitAcquired) eventStreamPermits.release();
				exchange.close();
			}
		}
	}

	private void streamOverview(HttpExchange exchange) {
		BlockingQueue<JsonObject> relayTrafficEvents = new ArrayBlockingQueue<>(MAX_PENDING_RELAY_TRAFFIC_EVENTS);
		Consumer<JsonObject> relayTrafficListener = event -> enqueueRelayTrafficEvent(relayTrafficEvents, event);
		service.addRelayTrafficListener(relayTrafficListener);
		try (var writer = new BufferedWriter(new OutputStreamWriter(
				exchange.getResponseBody(), StandardCharsets.UTF_8))) {
			String lastOverview = null;
			long lastHeartbeat = System.nanoTime();
			long nextOverviewPoll = 0;
			while (!Thread.currentThread().isInterrupted()) {
				int drainedEvents = 0;
				JsonObject relayTrafficEvent;
				while (drainedEvents++ < 64 && (relayTrafficEvent = relayTrafficEvents.poll()) != null) {
					writeSseEvent(writer, "relay-traffic", relayTrafficEvent.toString());
					lastHeartbeat = System.nanoTime();
				}
				long now = System.nanoTime();
				if (now >= nextOverviewPoll) {
					try {
						String currentOverview = service.overview().toString();
						if (!currentOverview.equals(lastOverview)) {
							writeSseEvent(writer, "overview", currentOverview);
							lastOverview = currentOverview;
							lastHeartbeat = System.nanoTime();
						}
					} catch (Exception exception) {
						if (exception instanceof InterruptedException) {
							Thread.currentThread().interrupt();
							break;
						}
						writeSseEvent(writer, "admin-error",
							error("Overview update failed: " + safeMessage(exception)).toString());
					}
					nextOverviewPoll = System.nanoTime()
							+ TimeUnit.MILLISECONDS.toNanos(OVERVIEW_POLL_INTERVAL_MILLIS);
					continue;
				}
				if (TimeUnit.NANOSECONDS.toMillis(now - lastHeartbeat) >= STREAM_KEEP_ALIVE_INTERVAL_MILLIS) {
					writer.write(": keepalive\n\n");
					writer.flush();
					lastHeartbeat = System.nanoTime();
				}
				long waitMillis = Math.max(1, Math.min(OVERVIEW_POLL_INTERVAL_MILLIS,
						TimeUnit.NANOSECONDS.toMillis(nextOverviewPoll - System.nanoTime())));
				try {
					JsonObject incomingTrafficEvent = relayTrafficEvents.poll(waitMillis, TimeUnit.MILLISECONDS);
					if (incomingTrafficEvent != null) {
						writeSseEvent(writer, "relay-traffic", incomingTrafficEvent.toString());
						lastHeartbeat = System.nanoTime();
					}
				} catch (InterruptedException exception) {
					Thread.currentThread().interrupt();
				}
			}
		} catch (IOException ignored) {
			// A closed browser connection ends its event stream.
		} finally {
			service.removeRelayTrafficListener(relayTrafficListener);
			exchange.close();
			eventStreamPermits.release();
		}
	}

	private static void enqueueRelayTrafficEvent(BlockingQueue<JsonObject> events, JsonObject event) {
		JsonObject copy = event.deepCopy();
		if (!events.offer(copy)) {
			events.poll();
			events.offer(copy);
		}
	}

	private static void writeSseEvent(BufferedWriter writer, String eventName, String data) throws IOException {
		writer.write("event: ");
		writer.write(eventName);
		writer.write("\ndata: ");
		writer.write(data);
		writer.write("\n\n");
		writer.flush();
	}

	private void serveOverview(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET for the overview"));
			return;
		}
		sendJson(exchange, 200, service.overview());
	}

	private void serveSettings(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to read settings"));
			return;
		}
		sendJson(exchange, 200, service.settings());
	}

	private void serveAuditLog(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to read the audit log"));
			return;
		}
		sendJson(exchange, 200, service.auditLog());
	}

	private void serveDiscordDiagnostics(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to read Discord diagnostics"));
			return;
		}
		sendJson(exchange, 200, service.discordDiagnostics());
	}

	private void serveWebhookDeliveries(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to read Discord webhook delivery history"));
			return;
		}
		sendJson(exchange, 200, service.webhookDeliveries());
	}

	private void servePlayerStatistics(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to read player statistics"));
			return;
		}
		Map<String, String> parameters = queryParameters(
				exchange.getRequestURI(), Set.of("range", "serverId", "userId", "startDate", "endDate"), "Statistics");
		sendJson(exchange, 200, service.playerStatistics(
				parameters.getOrDefault("range", "7d"), parameters.get("serverId"), parameters.get("userId"),
				parameters.get("startDate"), parameters.get("endDate")));
	}

	private void serveSessionGeography(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to read session geography"));
			return;
		}
		Map<String, String> parameters = queryParameters(
				exchange.getRequestURI(), Set.of("range", "serverId", "startDate", "endDate"), "Geography");
		sendJson(exchange, 200, service.sessionGeography(
				parameters.getOrDefault("range", "7d"), parameters.get("serverId"),
				parameters.get("startDate"), parameters.get("endDate")));
	}

	private static Map<String, String> queryParameters(URI requestUri, Set<String> allowedNames, String queryName) {
		String query = requestUri.getRawQuery();
		if (query == null || query.isEmpty()) {
			return Map.of();
		}
		if (query.length() > 1024) {
			throw new IllegalArgumentException(queryName + " query is too long");
		}
		Map<String, String> parameters = new LinkedHashMap<>();
		for (String parameter : query.split("&")) {
			int separator = parameter.indexOf('=');
			String name = URLDecoder.decode(separator < 0 ? parameter : parameter.substring(0, separator),
					StandardCharsets.UTF_8);
			String value = URLDecoder.decode(separator < 0 ? "" : parameter.substring(separator + 1),
					StandardCharsets.UTF_8);
			if (!allowedNames.contains(name)
					|| parameters.putIfAbsent(name, value) != null) {
				throw new IllegalArgumentException(queryName + " query parameters are invalid");
			}
		}
		return parameters;
	}

	private static void serveHealth(HttpExchange exchange, String status, int responseCode) throws IOException {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET for health checks"));
			return;
		}
		JsonObject response = new JsonObject();
		response.addProperty("status", status);
		sendJson(exchange, responseCode, response);
	}

	private void serveReadiness(HttpExchange exchange) throws IOException {
		boolean ready = service.isReady();
		serveHealth(exchange, ready ? "ready" : "starting", ready ? 200 : 503);
	}

	private void performAction(HttpExchange exchange) throws Exception {
		if (!exchange.getRequestMethod().equals("POST")) {
			sendJson(exchange, 405, error("Use POST to perform an action"));
			return;
		}
		if (!hasSameOrigin(exchange)) {
			sendJson(exchange, 403, error("Action requests must come from this admin panel origin"));
			return;
		}
		String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
		if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT)
				.startsWith("application/json")) {
			sendJson(exchange, 415, error("Content-Type must be application/json"));
			return;
		}
		byte[] requestBytes = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
		if (requestBytes.length > MAX_REQUEST_BYTES) {
			sendJson(exchange, 413, error("Action request is too large"));
			return;
		}
		var parsedRequest = JsonParser.parseString(new String(requestBytes, StandardCharsets.UTF_8));
		if (!parsedRequest.isJsonObject()) {
			throw new IllegalArgumentException("A JSON action request is required");
		}
		JsonObject request = parsedRequest.getAsJsonObject();
		if (request.has("fields") && !request.get("fields").isJsonObject()) {
			throw new IllegalArgumentException("Action fields must be a JSON object");
		}
		if (!request.has("action") || !request.get("action").isJsonPrimitive()
				|| !request.getAsJsonPrimitive("action").isString()) {
			throw new IllegalArgumentException("An action name is required");
		}
		JsonObject fields = request.has("fields") ? request.getAsJsonObject("fields") : new JsonObject();
		InetAddress remoteAddress = exchange.getRemoteAddress().getAddress();
		String sourceAddress = remoteAddress == null
				? exchange.getRemoteAddress().getHostString() : remoteAddress.getHostAddress();
		String output = service.perform(request.get("action").getAsString(), fields, sourceAddress);
		JsonObject response = new JsonObject();
		response.addProperty("message", output);
		sendJson(exchange, 200, response);
	}

	private boolean hasSameOrigin(HttpExchange exchange) {
		var requestHeaders = exchange.getRequestHeaders();
		var hostHeaders = requestHeaders.get("Host");
		var originHeaders = requestHeaders.get("Origin");
		if (hostHeaders == null || hostHeaders.size() != 1 || originHeaders == null || originHeaders.size() != 1) {
			return false;
		}
		try {
			URI hostUri = URI.create("http://" + hostHeaders.get(0));
			URI originUri = URI.create(originHeaders.get(0));
			String host = normalizedHost(hostUri.getHost());
			String originHost = normalizedHost(originUri.getHost());
			return hostUri.getRawUserInfo() == null && hostUri.getRawPath().isEmpty()
					&& hostUri.getRawQuery() == null && hostUri.getRawFragment() == null
					&& originUri.getScheme() != null && originUri.getScheme().equalsIgnoreCase("http")
					&& originUri.getRawUserInfo() == null && originUri.getRawPath().isEmpty()
					&& originUri.getRawQuery() == null && originUri.getRawFragment() == null
					&& host != null && host.equalsIgnoreCase(originHost)
					&& effectivePort(hostUri) == effectivePort(originUri)
					&& isLoopbackHost(host);
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static int effectivePort(URI uri) {
		if (uri.getPort() >= 0) {
			return uri.getPort();
		}
		return uri.getScheme() != null && uri.getScheme().equalsIgnoreCase("https") ? 443 : 80;
	}

	private static String normalizedHost(String host) {
		if (host == null) {
			return null;
		}
		if (host.startsWith("[") && host.endsWith("]")) {
			return host.substring(1, host.length() - 1);
		}
		return host;
	}

	private static boolean isLoopbackHost(String host) {
		if (host.equalsIgnoreCase("localhost")) {
			return true;
		}
		if (host.indexOf(':') >= 0) {
			if (!host.matches("[0-9a-fA-F:.]+")) {
				return false;
			}
			try {
				return InetAddress.getByName(host).isLoopbackAddress();
			} catch (IOException exception) {
				return false;
			}
		}
		String[] octets = host.split("\\.", -1);
		if (octets.length != 4) {
			return false;
		}
		try {
			int firstOctet = Integer.parseInt(octets[0]);
			for (String octet : octets) {
				int value = Integer.parseInt(octet);
				if (value < 0 || value > 255) {
					return false;
				}
			}
			return firstOctet == 127;
		} catch (NumberFormatException exception) {
			return false;
		}
	}

	private void serveAsset(HttpExchange exchange, String name, String contentType) throws IOException {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to load the panel"));
			return;
		}
		try (var input = AdminPanel.class.getResourceAsStream(RESOURCE_ROOT + name)) {
			if (input == null) {
				sendJson(exchange, 404, error("Panel asset not found"));
				return;
			}
			byte[] bytes = input.readAllBytes();
			exchange.getResponseHeaders().set("Content-Type", contentType);
			exchange.getResponseHeaders().set("Cache-Control", "no-store");
			exchange.sendResponseHeaders(200, bytes.length);
			exchange.getResponseBody().write(bytes);
		}
	}

	private static void addSecurityHeaders(HttpExchange exchange) {
		exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
		exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
		exchange.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
		exchange.getResponseHeaders().set("Content-Security-Policy",
				"default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' https://tile.openstreetmap.org; "
						+ "connect-src 'self'; object-src 'none'; "
						+ "base-uri 'none'; frame-ancestors 'none'");
	}

	private static JsonObject error(String message) {
		JsonObject response = new JsonObject();
		response.addProperty("error", message == null || message.isBlank() ? "Invalid request" : message);
		return response;
	}

	private static void sendJson(HttpExchange exchange, int status, JsonElement response) throws IOException {
		byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
	}

	private static String safeMessage(Exception exception) {
		return exception.getMessage() == null || exception.getMessage().isBlank()
				? exception.getClass().getSimpleName() : exception.getMessage();
	}
}