package eu.hexasis.baseline.admin;

import com.google.gson.JsonArray;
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
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Hosts the local web admin panel and its same-origin JSON API. */
public final class AdminPanel implements AutoCloseable {
	private static final int MAX_REQUEST_BYTES = 16 * 1024;
	static final int MAX_EVENT_STREAMS = 16;
	private static final String SESSION_COOKIE_NAME = "baseline-admin-session";
	private static final String OIDC_STATE_COOKIE_NAME = "baseline-admin-oidc-state";
	private static final String THEME_COOKIE_NAME = "baseline-admin-theme";
	private static final String DEFAULT_THEME = "clean-dark";
	private static final Set<String> SUPPORTED_THEMES = Set.of(
			"blade-runner", "minecraft", "hytale", "clean", DEFAULT_THEME, "clean-darker", "liquid-glass");
	private static final long OVERVIEW_POLL_INTERVAL_MILLIS = 1_000;
	private static final long OVERVIEW_AUDIT_POLL_INTERVAL_MILLIS = 5_000;
	private static final long STREAM_KEEP_ALIVE_INTERVAL_MILLIS = 15_000;
	private static final int MAX_PENDING_RELAY_TRAFFIC_EVENTS = 128;
	private static final String RESOURCE_ROOT = "/eu/hexasis/baseline/admin/";
	private final HttpServer server;
	private final AdminPanelService service;
	private final AdminAuthenticator authenticator;
	private final long startupTimeMillis;
	private final Supplier<String> serverName;
	private final Supplier<String> brandingImageUrl;
	private final AdminSession loopbackSession;
	private final ExecutorService executor;
	private final ExecutorService eventStreamExecutor;
	private final Semaphore eventStreamPermits = new Semaphore(MAX_EVENT_STREAMS);

	/**
	 * Creates an admin panel HTTP server bound to a loopback address, or any-local with OIDC authentication.
	 *
	 * @param address loopback address or any-local address and HTTP port
	 * @param service service that supplies panel data and operations
	 * @param authenticator OIDC authenticator, or null to allow loopback-only local access
	 * @throws IOException if the HTTP server cannot bind to the address
	 * @throws IllegalArgumentException if the address is not allowed for the authentication mode or a required
	 *                                  dependency is null
	 */
	public AdminPanel(InetSocketAddress address, AdminPanelService service, AdminAuthenticator authenticator)
			throws IOException {
		this(address, service, authenticator, System.currentTimeMillis(), "Central");
	}

	/**
	 * Creates an admin panel that reports the startup time of its central server to connected web clients.
	 *
	 * @param address loopback address or any-local address and HTTP port
	 * @param service service that supplies panel data and operations
	 * @param authenticator OIDC authenticator, or null to allow loopback-only local access
	 * @param startupTimeMillis cached central server startup time in milliseconds since the epoch
	 * @throws IOException if the HTTP server cannot bind to the address
	 * @throws IllegalArgumentException if the address is not allowed for the authentication mode, a required dependency
	 *                                  is null, or startupTimeMillis is not positive
	 */
	public AdminPanel(
			InetSocketAddress address, AdminPanelService service, AdminAuthenticator authenticator, long startupTimeMillis)
			throws IOException {
		this(address, service, authenticator, startupTimeMillis, "Central");
	}

	/**
	 * Creates an admin panel that uses the configured Central Server name in its branded pages.
	 *
	 * @param address loopback address or any-local address and HTTP port
	 * @param service service that supplies panel data and operations
	 * @param authenticator OIDC authenticator, or null to allow loopback-only local access
	 * @param startupTimeMillis cached central server startup time in milliseconds since the epoch
	 * @param serverName configured Central Server display name
	 * @throws IOException if the HTTP server cannot bind to the address
	 * @throws IllegalArgumentException if the address or a required value is invalid
	 */
	public AdminPanel(InetSocketAddress address, AdminPanelService service, AdminAuthenticator authenticator,
			long startupTimeMillis, String serverName) throws IOException {
		this(address, service, authenticator, startupTimeMillis, () -> serverName);
	}

	/**
	 * Creates an admin panel whose page title can reflect runtime Central Server setting changes.
	 *
	 * @param address loopback address or any-local address and HTTP port
	 * @param service service that supplies panel data and operations
	 * @param authenticator OIDC authenticator, or null to allow loopback-only local access
	 * @param startupTimeMillis cached central server startup time in milliseconds since the epoch
	 * @param serverName supplier for the configured Central Server display name
	 * @throws IOException if the HTTP server cannot bind to the address
	 * @throws IllegalArgumentException if the address or a required value is invalid
	 */
	public AdminPanel(InetSocketAddress address, AdminPanelService service, AdminAuthenticator authenticator,
			long startupTimeMillis, Supplier<String> serverName) throws IOException {
		this(address, service, authenticator, startupTimeMillis, serverName, () -> AdminBrandingImage.DEFAULT_URL);
	}

	/**
	 * Creates an admin panel with configurable Central Server branding.
	 *
	 * @param address loopback address or any-local address and HTTP port
	 * @param service service that supplies panel data and operations
	 * @param authenticator OIDC authenticator, or null to allow loopback-only local access
	 * @param startupTimeMillis cached central server startup time in milliseconds since the epoch
	 * @param serverName supplier for the configured Central Server display name
	 * @param brandingImageUrl supplier for the favicon and header logo URL
	 * @throws IOException if the HTTP server cannot bind to the address
	 * @throws IllegalArgumentException if the address or a required value is invalid
	 */
	public AdminPanel(InetSocketAddress address, AdminPanelService service, AdminAuthenticator authenticator,
			long startupTimeMillis, Supplier<String> serverName, Supplier<String> brandingImageUrl) throws IOException {
		if (address == null || address.getAddress() == null
				|| (!address.getAddress().isLoopbackAddress() && !address.getAddress().isAnyLocalAddress())) {
			throw new IllegalArgumentException("The admin panel must bind to a loopback or any-local address");
		}
		if (service == null) {
			throw new IllegalArgumentException("Admin panel service must not be null");
		}
		if (authenticator == null && !address.getAddress().isLoopbackAddress()) {
			throw new IllegalArgumentException("The admin panel must bind to loopback when OIDC is not configured");
		}
		if (startupTimeMillis <= 0) {
			throw new IllegalArgumentException("Central server startup time must be positive");
		}
		if (serverName == null || serverName.get() == null || serverName.get().isBlank()) {
			throw new IllegalArgumentException("Central server name must not be blank");
		}
		if (brandingImageUrl == null) {
			throw new IllegalArgumentException("Admin panel branding image URL must not be null");
		}
		AdminBrandingImage.normalizeUrl(brandingImageUrl.get());
		this.service = service;
		this.authenticator = authenticator;
		this.startupTimeMillis = startupTimeMillis;
		this.serverName = serverName;
		this.brandingImageUrl = brandingImageUrl;
		loopbackSession = authenticator == null
				? new AdminSession("local-loopback", "local-loopback", UUID.randomUUID().toString(),
						Long.MAX_VALUE, Long.MAX_VALUE, false)
				: null;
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
		if (authenticator == null && !exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
			sendJson(exchange, 403, error("The admin panel is available only from loopback when OIDC is not configured"));
			exchange.close();
			return;
		}
		String path = exchange.getRequestURI().getPath();
		if (path.equals("/api/events")) {
			AdminSession session = currentSession(exchange);
			if (session == null) {
				sendJson(exchange, 401, error("Sign in is required"));
				exchange.close();
				return;
			}
			serveEvents(exchange, session);
			return;
		}
		try {
			if (path.equals("/health/live")) {
				serveHealth(exchange, "live", 200);
				return;
			}
			if (path.equals("/health/ready")) {
				serveReadiness(exchange);
				return;
			}
			if (path.equals("/auth/login")) {
				beginLogin(exchange);
				return;
			}
			if (path.equals("/auth/callback")) {
				completeLogin(exchange);
				return;
			}
			AdminSession session = currentSession(exchange);
			if (session == null) {
				rejectUnauthenticatedRequest(exchange, path);
				return;
			}
			if (path.equals("/auth/logout")) {
				logout(exchange, session);
				return;
			}
			if (session.viewer() && (path.equals("/traffic") || path.equals("/audit"))) {
				redirect(exchange, "/overview");
				return;
			}
			if (session.viewer() && (path.equals("/api/audit") || path.equals("/api/settings"))) {
				sendJson(exchange, 403, error("Viewer sessions cannot access administrative settings or audit history"));
				return;
			}
			switch (path) {
				case "/", "/overview", "/statistics", "/world-map", "/users", "/accounts", "/links", "/roles",
						"/servers", "/channels", "/mappings", "/discord", "/operations", "/traffic", "/audit", "/status", "/settings" ->
					serveAsset(exchange, "index.html", "text/html; charset=utf-8", session.csrfToken(),
							authenticator == null ? "loopback" : "oidc", session.viewer());
				case "/assets/favicon.png" -> serveAsset(exchange, "assets/favicon.png", "image/png");
				case "/app.css" -> serveAsset(exchange, "app.css", "text/css; charset=utf-8");
				case "/themes/blade-runner.css" -> serveAsset(exchange, "themes/blade-runner.css", "text/css; charset=utf-8");
				case "/themes/minecraft.css" -> serveAsset(exchange, "themes/minecraft.css", "text/css; charset=utf-8");
				case "/themes/hytale.css" -> serveAsset(exchange, "themes/hytale.css", "text/css; charset=utf-8");
				case "/themes/clean.css" -> serveAsset(exchange, "themes/clean.css", "text/css; charset=utf-8");
				case "/themes/clean-dark.css" -> serveAsset(exchange, "themes/clean-dark.css", "text/css; charset=utf-8");
				case "/themes/clean-darker.css" -> serveAsset(exchange, "themes/clean-darker.css", "text/css; charset=utf-8");
				case "/themes/liquid-glass.css" -> serveAsset(exchange, "themes/liquid-glass.css", "text/css; charset=utf-8");
				case "/js/app.js" -> serveAsset(exchange, "js/app.js", "text/javascript; charset=utf-8");
				case "/js/audit_log.js" -> serveAsset(exchange, "js/audit_log.js", "text/javascript; charset=utf-8");
				case "/js/player_stats.js" -> serveAsset(exchange, "js/player_stats.js", "text/javascript; charset=utf-8");
				case "/js/date-range-filter.js" -> serveAsset(exchange, "js/date-range-filter.js", "text/javascript; charset=utf-8");
				case "/js/state.js" -> serveAsset(exchange, "js/state.js", "text/javascript; charset=utf-8");
				case "/js/dom.js" -> serveAsset(exchange, "js/dom.js", "text/javascript; charset=utf-8");
				case "/js/theme.js" -> serveAsset(exchange, "js/theme.js", "text/javascript; charset=utf-8");
				case "/js/table-search.js" -> serveAsset(exchange, "js/table-search.js", "text/javascript; charset=utf-8");
				case "/js/users.js" -> serveAsset(exchange, "js/users.js", "text/javascript; charset=utf-8");
				case "/js/links.js" -> serveAsset(exchange, "js/links.js", "text/javascript; charset=utf-8");
				case "/js/servers.js" -> serveAsset(exchange, "js/servers.js", "text/javascript; charset=utf-8");
				case "/js/channels.js" -> serveAsset(exchange, "js/channels.js", "text/javascript; charset=utf-8");
				case "/js/roles.js" -> serveAsset(exchange, "js/roles.js", "text/javascript; charset=utf-8");
				case "/js/server-scopes.js" -> serveAsset(exchange, "js/server-scopes.js", "text/javascript; charset=utf-8");
				case "/js/mappings.js" -> serveAsset(exchange, "js/mappings.js", "text/javascript; charset=utf-8");
				case "/js/overview.js" -> serveAsset(exchange, "js/overview.js", "text/javascript; charset=utf-8");
				case "/js/relay_traffic.js" -> serveAsset(exchange, "js/relay_traffic.js", "text/javascript; charset=utf-8");
				case "/js/world_map.js" -> serveAsset(exchange, "js/world_map.js", "text/javascript; charset=utf-8");
				case "/js/actions.js" -> serveAsset(exchange, "js/actions.js", "text/javascript; charset=utf-8");
				case "/js/resource-drafts.js" -> serveAsset(exchange, "js/resource-drafts.js", "text/javascript; charset=utf-8");
				case "/js/viewer-mode.js" -> serveAsset(exchange, "js/viewer-mode.js", "text/javascript; charset=utf-8");
				case "/js/server-startup.js" -> serveAsset(exchange, "js/server-startup.js", "text/javascript; charset=utf-8");
				case "/js/admin-app.js" -> serveAsset(exchange, "js/admin-app.js", "text/javascript; charset=utf-8");
				case "/api/overview" -> serveOverview(exchange);
				case "/api/settings" -> serveSettings(exchange);
				case "/api/audit" -> serveAuditLog(exchange);
				case "/api/discord-diagnostics" -> serveDiscordDiagnostics(exchange);
				case "/api/discord-deliveries" -> serveWebhookDeliveries(exchange);
				case "/api/statistics" -> servePlayerStatistics(exchange);
				case "/api/geography" -> serveSessionGeography(exchange);
				case "/api/action" -> performAction(exchange, session);
				default -> sendJson(exchange, 404, error("Not found"));
			}
		} catch (IllegalArgumentException | JsonSyntaxException exception) {
			sendJson(exchange, 400, error(exception.getMessage()));
		} catch (SecurityException exception) {
			sendJson(exchange, 401, error("Sign-in could not be verified"));
		} catch (Exception exception) {
			sendJson(exchange, 500, error("Admin operation failed: " + safeMessage(exception)));
		} finally {
			exchange.close();
		}
	}

	private void beginLogin(HttpExchange exchange) throws IOException {
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to sign in"));
			return;
		}
		AdminSession session = currentSession(exchange);
		if (session != null) {
			redirect(exchange, "/");
			return;
		}
		try {
			URI authorizationUri = authenticator.authorizationUri();
			String state = queryParameter(authorizationUri, "state");
			if (state == null || !state.matches("[A-Za-z0-9_-]{43}")) {
				throw new IOException("OIDC authorization request did not contain a valid state");
			}
			setOidcStateCookie(exchange, state);
			redirect(exchange, authorizationUri.toString());
		} catch (IOException exception) {
			sendJson(exchange, 503, error("Pocket ID is unavailable; try signing in again later"));
		}
	}

	private void completeLogin(HttpExchange exchange) throws IOException {
		if (authenticator == null) {
			sendJson(exchange, 404, error("OIDC sign-in is not configured"));
			return;
		}
		if (!exchange.getRequestMethod().equals("GET")) {
			sendJson(exchange, 405, error("Use GET to complete sign-in"));
			return;
		}
		Map<String, String> parameters = queryParameters(exchange.getRequestURI(),
				Set.of("code", "state", "error", "error_description", "error_uri", "iss", "session_state"),
				"Sign-in", true);
		String state = parameters.get("state");
		String stateCookie = requestCookie(exchange, OIDC_STATE_COOKIE_NAME, "[A-Za-z0-9_-]{43}");
		if (state == null || stateCookie == null || !constantTimeEquals(state, stateCookie)) {
			sendJson(exchange, 401, error("OIDC sign-in state is invalid or expired"));
			return;
		}
		String responseIssuer = parameters.get("iss");
		if (responseIssuer != null && !responseIssuer.equals(authenticator.issuer().toString())) {
			authenticator.cancelLogin(state);
			clearOidcStateCookie(exchange);
			sendJson(exchange, 401, error("OIDC authorization response issuer does not match"));
			return;
		}
		if (parameters.containsKey("error")) {
			authenticator.cancelLogin(state);
			clearOidcStateCookie(exchange);
			sendJson(exchange, 401, error("Pocket ID sign-in was not completed"));
			return;
		}
		AdminSession session;
		try {
			session = authenticator.completeLogin(parameters.get("code"), state);
		} finally {
			clearOidcStateCookie(exchange);
		}
		setSessionCookie(exchange, session);
		redirect(exchange, "/");
	}

	private void logout(HttpExchange exchange, AdminSession session) throws IOException {
		if (!exchange.getRequestMethod().equals("POST")) {
			sendJson(exchange, 405, error("Use POST to sign out"));
			return;
		}
		if (!hasValidCsrfToken(exchange, session)) {
			sendJson(exchange, 403, error("Sign-out request failed CSRF validation"));
			return;
		}
		if (authenticator != null) {
			authenticator.logout(session.sessionId());
			clearSessionCookie(exchange);
		}
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(204, -1);
	}

	private AdminSession currentSession(HttpExchange exchange) {
		return authenticator == null ? loopbackSession
				: authenticator.findSession(sessionCookie(exchange)).orElse(null);
	}

	private void rejectUnauthenticatedRequest(HttpExchange exchange, String path) throws IOException {
		if (path.startsWith("/api/")) {
			sendJson(exchange, 401, error("Sign in is required"));
		} else {
			redirect(exchange, "/auth/login");
		}
	}

	private static String sessionCookie(HttpExchange exchange) {
		return requestCookie(exchange, SESSION_COOKIE_NAME, "[A-Za-z0-9_-]{43}");
	}

	private static String requestCookie(HttpExchange exchange, String name, String allowedValuePattern) {
		var cookieHeaders = exchange.getRequestHeaders().get("Cookie");
		if (cookieHeaders == null) {
			return null;
		}
		String sessionId = null;
		for (String cookieHeader : cookieHeaders) {
			for (String cookie : cookieHeader.split(";")) {
				String[] parts = cookie.strip().split("=", 2);
				if (parts.length == 2 && parts[0].equals(name)) {
					if (sessionId != null || !parts[1].matches(allowedValuePattern)) {
						return null;
					}
					sessionId = parts[1];
				}
			}
		}
		return sessionId;
	}

	private static String queryParameter(URI uri, String name) throws IOException {
		String query = uri.getRawQuery();
		if (query == null || query.length() > 4096) {
			return null;
		}
		String value = null;
		for (String parameter : query.split("&")) {
			int separator = parameter.indexOf('=');
			String parameterName = URLDecoder.decode(
					separator < 0 ? parameter : parameter.substring(0, separator), StandardCharsets.UTF_8);
			if (parameterName.equals(name)) {
				if (value != null) {
					throw new IOException("OIDC authorization request contains duplicate state values");
				}
				value = URLDecoder.decode(
						separator < 0 ? "" : parameter.substring(separator + 1), StandardCharsets.UTF_8);
			}
		}
		return value;
	}

	private void setOidcStateCookie(HttpExchange exchange, String state) {
		exchange.getResponseHeaders().add("Set-Cookie", OIDC_STATE_COOKIE_NAME + "=" + state
				+ "; Path=/auth/callback; Max-Age=300; HttpOnly; SameSite=Lax"
				+ (secureCookies() ? "; Secure" : ""));
	}

	private void clearOidcStateCookie(HttpExchange exchange) {
		exchange.getResponseHeaders().add("Set-Cookie", OIDC_STATE_COOKIE_NAME
				+ "=; Path=/auth/callback; Max-Age=0; HttpOnly; SameSite=Lax"
				+ (secureCookies() ? "; Secure" : ""));
	}

	private static boolean constantTimeEquals(String first, String second) {
		return MessageDigest.isEqual(first.getBytes(StandardCharsets.US_ASCII),
				second.getBytes(StandardCharsets.US_ASCII));
	}

	private boolean hasValidCsrfToken(HttpExchange exchange, AdminSession session) {
		var csrfHeaders = exchange.getRequestHeaders().get("X-CSRF-Token");
		if (!hasSameOrigin(exchange) || csrfHeaders == null || csrfHeaders.size() != 1) {
			return false;
		}
		byte[] expected = session.csrfToken().getBytes(StandardCharsets.US_ASCII);
		byte[] supplied = csrfHeaders.get(0).getBytes(StandardCharsets.US_ASCII);
		return MessageDigest.isEqual(expected, supplied);
	}

	private void setSessionCookie(HttpExchange exchange, AdminSession session) {
		exchange.getResponseHeaders().add("Set-Cookie", SESSION_COOKIE_NAME + "=" + session.sessionId()
				+ "; Path=/; Max-Age=" + AdminSessionStore.sessionCookieMaxAgeSeconds()
				+ "; HttpOnly; SameSite=Lax" + (secureCookies() ? "; Secure" : ""));
	}

	private void clearSessionCookie(HttpExchange exchange) {
		exchange.getResponseHeaders().add("Set-Cookie", SESSION_COOKIE_NAME
				+ "=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax"
				+ (secureCookies() ? "; Secure" : ""));
	}

	private boolean secureCookies() {
		return authenticator != null && authenticator.secureCookies();
	}

	private static void redirect(HttpExchange exchange, String location) throws IOException {
		exchange.getResponseHeaders().set("Location", location);
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(302, -1);
	}

	private void serveEvents(HttpExchange exchange, AdminSession session) throws IOException {
		boolean streamScheduled = false;
		boolean permitAcquired = false;
		try {
			if (!exchange.getRequestMethod().equals("GET")) {
				sendJson(exchange, 405, error("Use GET to receive overview updates"));
				return;
			}
			Map<String, String> parameters;
			try {
				parameters = queryParameters(exchange.getRequestURI(), Set.of("viewer"), "Event stream");
			} catch (IllegalArgumentException exception) {
				sendJson(exchange, 400, error(exception.getMessage()));
				return;
			}
			String viewerParameter = parameters.get("viewer");
			if (viewerParameter != null && !Set.of("true", "false").contains(viewerParameter)) {
				sendJson(exchange, 400, error("Event stream viewer parameter must be true or false"));
				return;
			}
			boolean includePrivateData = !session.viewer() && !Boolean.parseBoolean(viewerParameter);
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
				eventStreamExecutor.execute(
						() -> streamOverview(exchange, session.sessionId(), includePrivateData));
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

	private void streamOverview(HttpExchange exchange, String sessionId, boolean includePrivateData) {
		BlockingQueue<JsonObject> relayTrafficEvents = new ArrayBlockingQueue<>(MAX_PENDING_RELAY_TRAFFIC_EVENTS);
		Consumer<JsonObject> relayTrafficListener = includePrivateData
				? event -> enqueueRelayTrafficEvent(relayTrafficEvents, event)
				: null;
		if (relayTrafficListener != null) {
			service.addRelayTrafficListener(relayTrafficListener);
		}
		try (var writer = new BufferedWriter(new OutputStreamWriter(
				exchange.getResponseBody(), StandardCharsets.UTF_8))) {
			writeSseEvent(writer, "server-started", Long.toString(startupTimeMillis));
			String lastOverview = null;
			String lastAuditLog = null;
			long lastHeartbeat = System.nanoTime();
			long nextOverviewPoll = 0;
			long nextAuditPoll = 0;
			long nextSessionValidation = 0;
			while (!Thread.currentThread().isInterrupted()) {
				int drainedEvents = 0;
				JsonObject relayTrafficEvent;
				while (includePrivateData && drainedEvents++ < 64
						&& (relayTrafficEvent = relayTrafficEvents.poll()) != null) {
					writeSseEvent(writer, "relay-traffic", relayTrafficEvent.toString());
					lastHeartbeat = System.nanoTime();
				}
				long now = System.nanoTime();
				if (now >= nextSessionValidation) {
					if (!isSessionActive(sessionId)) {
						break;
					}
					nextSessionValidation = now + TimeUnit.SECONDS.toNanos(1);
				}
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
					if (includePrivateData && System.nanoTime() >= nextAuditPoll) {
						try {
							String currentAuditLog = recentOverviewAuditLog();
							if (!currentAuditLog.equals(lastAuditLog)) {
								writeSseEvent(writer, "overview-audit", currentAuditLog);
								lastAuditLog = currentAuditLog;
								lastHeartbeat = System.nanoTime();
							}
						} catch (Exception exception) {
							if (exception instanceof InterruptedException) {
								Thread.currentThread().interrupt();
								break;
							}
						}
						nextAuditPoll = System.nanoTime()
								+ TimeUnit.MILLISECONDS.toNanos(OVERVIEW_AUDIT_POLL_INTERVAL_MILLIS);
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
					if (includePrivateData && incomingTrafficEvent != null) {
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
			if (relayTrafficListener != null) {
				service.removeRelayTrafficListener(relayTrafficListener);
			}
			exchange.close();
			eventStreamPermits.release();
		}
	}

	private String recentOverviewAuditLog() throws Exception {
		JsonArray recentEntries = new JsonArray();
		JsonArray entries = service.auditLog();
		for (int index = 0; index < Math.min(20, entries.size()); index++) {
			recentEntries.add(entries.get(index));
		}
		return recentEntries.toString();
	}

	private boolean isSessionActive(String sessionId) {
		return authenticator == null
				? loopbackSession.sessionId().equals(sessionId)
				: authenticator.findSession(sessionId).isPresent();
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
		return queryParameters(requestUri, allowedNames, queryName, false);
	}

	private static Map<String, String> queryParameters(
			URI requestUri, Set<String> allowedNames, String queryName, boolean ignoreUnknownNames) {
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
			if (!allowedNames.contains(name)) {
				if (ignoreUnknownNames) {
					continue;
				}
				throw new IllegalArgumentException(queryName + " query parameters are invalid");
			}
			if (parameters.putIfAbsent(name, value) != null) {
				throw new IllegalArgumentException(queryName + " query parameters are invalid");
			}
		}
		return parameters;
	}

	private void serveHealth(HttpExchange exchange, String status, int responseCode) throws IOException {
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

	private void performAction(HttpExchange exchange, AdminSession session) throws Exception {
		if (!exchange.getRequestMethod().equals("POST")) {
			sendJson(exchange, 405, error("Use POST to perform an action"));
			return;
		}
		if (session.viewer()) {
			sendJson(exchange, 403, error("Viewer sessions cannot perform administrative actions"));
			return;
		}
		if (!hasValidCsrfToken(exchange, session)) {
			sendJson(exchange, 403, error("Action request failed CSRF validation"));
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
		String action = request.get("action").getAsString();
		String output = service.perform(action, fields, sourceAddress, session.subject());
		JsonObject response = new JsonObject();
		response.addProperty("message", output);
		sendJson(exchange, 200, response);
		service.afterActionResponse(action);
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
			String originScheme = originUri.getScheme();
			boolean supportedOriginScheme = originScheme != null
					&& (originScheme.equalsIgnoreCase("http") || originScheme.equalsIgnoreCase("https"));
			boolean configuredOriginScheme = secureCookies()
				? originScheme != null && originScheme.equalsIgnoreCase("https")
				: originScheme != null && originScheme.equalsIgnoreCase("http");
			int defaultOriginPort = originScheme != null && originScheme.equalsIgnoreCase("https") ? 443 : 80;
			int hostPort = hostUri.getPort() >= 0 ? hostUri.getPort() : defaultOriginPort;
			return hostUri.getRawUserInfo() == null && hostUri.getRawPath().isEmpty()
					&& hostUri.getRawQuery() == null && hostUri.getRawFragment() == null
					&& supportedOriginScheme && configuredOriginScheme
					&& originUri.getRawUserInfo() == null && originUri.getRawPath().isEmpty()
					&& originUri.getRawQuery() == null && originUri.getRawFragment() == null
					&& host != null && host.equalsIgnoreCase(originHost)
					&& hostPort == effectivePort(originUri);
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

	private void serveAsset(HttpExchange exchange, String name, String contentType) throws IOException {
		serveAsset(exchange, name, contentType, null, null, false);
	}

	private void serveAsset(HttpExchange exchange, String name, String contentType, String csrfToken)
			throws IOException {
		serveAsset(exchange, name, contentType, csrfToken, null, false);
	}

	private void serveAsset(
			HttpExchange exchange, String name, String contentType, String csrfToken,
			String authMode, boolean viewerMode) throws IOException {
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
			if (csrfToken != null) {
				String html = new String(bytes, StandardCharsets.UTF_8)
						.replace("__BASELINE_CSRF_TOKEN__", csrfToken)
						.replace("__BASELINE_SERVER_NAME__", escapeHtml(serverName.get()))
						.replace("__BASELINE_LOGO_URL__", escapeHtml(AdminBrandingImage.normalizeUrl(brandingImageUrl.get())));
				if (authMode != null) {
					html = html.replace("__BASELINE_AUTH_MODE__", authMode)
							.replace("__BASELINE_VIEWER_MODE__", Boolean.toString(viewerMode));
				}
				bytes = html.getBytes(StandardCharsets.UTF_8);
			}
			exchange.getResponseHeaders().set("Content-Type", contentType);
			exchange.getResponseHeaders().set("Cache-Control", "no-store");
			exchange.sendResponseHeaders(200, bytes.length);
			exchange.getResponseBody().write(bytes);
		}
	}

	private void addSecurityHeaders(HttpExchange exchange) {
		exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
		exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
		exchange.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
		String logoImageSource = AdminBrandingImage.contentSecurityPolicySource(brandingImageUrl.get());
		exchange.getResponseHeaders().set("Content-Security-Policy",
				"default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' https://tile.openstreetmap.org "
						+ logoImageSource + "; connect-src 'self'; object-src 'none'; "
						+ "base-uri 'none'; frame-ancestors 'none'");
	}

	private static JsonObject error(String message) {
		JsonObject response = new JsonObject();
		response.addProperty("error", message == null || message.isBlank() ? "Invalid request" : message);
		return response;
	}

	private void sendJson(HttpExchange exchange, int status, JsonElement response) throws IOException {
		String path = exchange.getRequestURI().getPath();
		if (status >= 400 && !path.equals("/api") && !path.startsWith("/api/")
				&& !path.startsWith("/health/")) {
			sendErrorPage(exchange, status);
			return;
		}
		byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
	}

	private void sendErrorPage(HttpExchange exchange, int status) throws IOException {
		String html;
		try (var input = AdminPanel.class.getResourceAsStream(RESOURCE_ROOT + "error.html")) {
			if (input == null) {
				throw new IOException("Admin panel error page template is unavailable");
			}
			html = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
		String title = errorTitle(status);
		byte[] bytes = html.replace("__BASELINE_ERROR_CODE__", Integer.toString(status))
				.replace("__BASELINE_ERROR_TITLE__", escapeHtml(title))
				.replace("__BASELINE_SERVER_NAME__", escapeHtml(serverName.get()))
				.replace("__BASELINE_LOGO_URL__", escapeHtml(AdminBrandingImage.normalizeUrl(brandingImageUrl.get())))
				.replace("__BASELINE_THEME_STYLESHEET__", "/themes/" + selectedTheme(exchange) + ".css")
				.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
	}

	private static String selectedTheme(HttpExchange exchange) {
		String theme = requestCookie(exchange, THEME_COOKIE_NAME, "[a-z0-9-]{1,32}");
		if ("amoled".equals(theme)) {
			return "clean-darker";
		}
		return theme != null && SUPPORTED_THEMES.contains(theme) ? theme : DEFAULT_THEME;
	}

	private static String errorTitle(int status) {
		return switch (status) {
			case 400 -> "Bad Request";
			case 401 -> "Unauthorized";
			case 403 -> "Forbidden";
			case 404 -> "Not Found";
			case 405 -> "Method Not Allowed";
			case 408 -> "Request Timeout";
			case 409 -> "Conflict";
			case 410 -> "Gone";
			case 413 -> "Content Too Large";
			case 414 -> "URI Too Long";
			case 415 -> "Unsupported Media Type";
			case 422 -> "Unprocessable Content";
			case 429 -> "Too Many Requests";
			case 500 -> "Internal Server Error";
			case 501 -> "Not Implemented";
			case 502 -> "Bad Gateway";
			case 503 -> "Service Unavailable";
			case 504 -> "Gateway Timeout";
			default -> "Request Failed";
		};
	}

	private static String escapeHtml(String value) {
		return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
				.replace("\"", "&quot;").replace("'", "&#39;");
	}

	private static String safeMessage(Exception exception) {
		return exception.getMessage() == null || exception.getMessage().isBlank()
				? exception.getClass().getSimpleName() : exception.getMessage();
	}
}