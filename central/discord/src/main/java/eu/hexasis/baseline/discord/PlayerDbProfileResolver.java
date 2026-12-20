package eu.hexasis.baseline.discord;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Pattern;

/** Resolves Minecraft and Hytale profiles through the PlayerDB API. */
public final class PlayerDbProfileResolver implements GameProfileResolver {
	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
	private static final Pattern COMPACT_UUID = Pattern.compile("[0-9a-fA-F]{32}");

	private final HttpClient httpClient;
	private final URI apiBaseUri;
	private final String userAgent;

	public PlayerDbProfileResolver(HttpClient httpClient, URI apiBaseUri, String userAgent) {
		this.httpClient = Objects.requireNonNull(httpClient, "HTTP client is required");
		if (apiBaseUri == null || !apiBaseUri.isAbsolute() || apiBaseUri.getHost() == null
				|| !(apiBaseUri.getScheme().equalsIgnoreCase("http")
						|| apiBaseUri.getScheme().equalsIgnoreCase("https"))
				|| !apiBaseUri.getPath().endsWith("/")) {
			throw new IllegalArgumentException("PlayerDB API base URI must be an absolute HTTP(S) URI ending in '/'");
		}
		if (userAgent == null || userAgent.isBlank()) {
			throw new IllegalArgumentException("An identifying HTTP User-Agent is required");
		}
		this.apiBaseUri = apiBaseUri;
		this.userAgent = userAgent;
	}

	@Override
	public CompletableFuture<Optional<UUID>> resolve(String platform, String username) {
		String normalizedPlatform = normalizePlatform(platform);
		validateIdentifier(username);
		return lookup(normalizedPlatform, username).thenApply(player -> player.map(PlayerDbProfileResolver::profileId));
	}

	@Override
	public CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId) {
		String normalizedPlatform = normalizePlatform(platform);
		if (playerId == null) {
			throw new IllegalArgumentException("Player UUID must not be null");
		}
		return lookup(normalizedPlatform, playerId.toString()).thenApply(player -> player.map(value -> {
			JsonElement username = value.get("username");
			if (username == null || !username.isJsonPrimitive() || !username.getAsJsonPrimitive().isString()
					|| username.getAsString().isBlank()) {
				throw invalidResponse("PlayerDB returned a profile without a valid username", null);
			}
			return username.getAsString();
		}));
	}

	private CompletableFuture<Optional<JsonObject>> lookup(String platform, String identifier) {
		URI requestUri = apiBaseUri.resolve(platform + "/" + encodePathSegment(identifier));
		HttpRequest request = HttpRequest.newBuilder(requestUri)
				.timeout(REQUEST_TIMEOUT)
				.header("Accept", "application/json")
				.header("User-Agent", userAgent)
				.GET()
				.build();
		return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
				.thenApply(PlayerDbProfileResolver::parsePlayerResponse);
	}

	private static Optional<JsonObject> parsePlayerResponse(HttpResponse<String> response) {
		if (response.statusCode() == 204 || response.statusCode() == 404) {
			return Optional.empty();
		}
		if (response.statusCode() != 200) {
			throw invalidResponse("PlayerDB lookup returned HTTP " + response.statusCode(), null);
		}
		try {
			JsonObject document = JsonParser.parseString(response.body()).getAsJsonObject();
			JsonElement success = document.get("success");
			if (success == null || !success.isJsonPrimitive() || !success.getAsJsonPrimitive().isBoolean()) {
				throw invalidResponse("PlayerDB returned an invalid response", null);
			}
			if (!success.getAsBoolean()) {
				return Optional.empty();
			}
			JsonElement data = document.get("data");
			if (data == null || !data.isJsonObject()) {
				throw invalidResponse("PlayerDB returned an invalid response", null);
			}
			JsonElement player = data.getAsJsonObject().get("player");
			if (player == null || !player.isJsonObject()) {
				throw invalidResponse("PlayerDB returned an invalid response", null);
			}
			return Optional.of(player.getAsJsonObject());
		} catch (CompletionException exception) {
			throw exception;
		} catch (RuntimeException exception) {
			throw invalidResponse("PlayerDB returned an invalid response", exception);
		}
	}

	private static UUID profileId(JsonObject player) {
		JsonElement id = player.get("id");
		if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isString()) {
			throw invalidResponse("PlayerDB returned a profile without a valid UUID", null);
		}
		String value = id.getAsString();
		if (COMPACT_UUID.matcher(value).matches()) {
			value = value.substring(0, 8) + "-" + value.substring(8, 12) + "-" + value.substring(12, 16)
					+ "-" + value.substring(16, 20) + "-" + value.substring(20);
		}
		try {
			UUID profileId = UUID.fromString(value);
			if (!profileId.toString().equalsIgnoreCase(value)) {
				throw new IllegalArgumentException("UUID is not canonical");
			}
			return profileId;
		} catch (IllegalArgumentException exception) {
			throw invalidResponse("PlayerDB returned a profile without a valid UUID", exception);
		}
	}

	private static String normalizePlatform(String platform) {
		if (platform == null) {
			throw new IllegalArgumentException("Platform must be minecraft or hytale");
		}
		String normalized = platform.toLowerCase(Locale.ROOT);
		if (!normalized.equals("minecraft") && !normalized.equals("hytale")) {
			throw new IllegalArgumentException("Platform must be minecraft or hytale");
		}
		return normalized;
	}

	private static void validateIdentifier(String identifier) {
		if (identifier == null || identifier.isBlank() || identifier.length() > 64
				|| identifier.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Player username must contain 1-64 non-control characters");
		}
	}

	private static String encodePathSegment(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
	}

	private static CompletionException invalidResponse(String message, Throwable cause) {
		return new CompletionException(cause == null ? new IOException(message) : new IOException(message, cause));
	}
}