package eu.hexasis.baseline.discord;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Looks up Minecraft profiles through Mojang's public username lookup endpoint. */
public final class MojangProfileResolver implements MinecraftUsernameResolver {
	private static final URI PROFILE_ENDPOINT = URI.create("https://api.mojang.com/users/profiles/minecraft/");
	private static final Pattern VALID_USERNAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
	private static final Pattern PROFILE_ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F]{32})\"");
	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

	private final HttpClient httpClient;
	private final URI profileEndpoint;

	public MojangProfileResolver() {
		this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build(), PROFILE_ENDPOINT);
	}

	MojangProfileResolver(HttpClient httpClient, URI profileEndpoint) {
		this.httpClient = httpClient;
		this.profileEndpoint = profileEndpoint;
	}

	@Override
	public CompletableFuture<Optional<UUID>> resolve(String username) {
		if (username == null || !VALID_USERNAME.matcher(username).matches()) {
			throw new IllegalArgumentException("Minecraft username must contain 3-16 letters, numbers, or underscores");
		}
		HttpRequest request = HttpRequest.newBuilder(profileEndpoint.resolve(username))
				.timeout(REQUEST_TIMEOUT)
				.header("Accept", "application/json")
				.GET()
				.build();
		return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
				.thenApply(MojangProfileResolver::parseProfileResponse);
	}

	private static Optional<UUID> parseProfileResponse(HttpResponse<String> response) {
		if (response.statusCode() == 204 || response.statusCode() == 404) {
			return Optional.empty();
		}
		if (response.statusCode() != 200) {
			throw new CompletionException(new IOException(
					"Minecraft profile lookup returned HTTP " + response.statusCode()));
		}
		Matcher matcher = PROFILE_ID.matcher(response.body());
		if (!matcher.find()) {
			throw new CompletionException(new IOException("Minecraft profile lookup returned an invalid response"));
		}
		String compactId = matcher.group(1);
		String canonicalId = compactId.substring(0, 8) + "-" + compactId.substring(8, 12) + "-"
				+ compactId.substring(12, 16) + "-" + compactId.substring(16, 20) + "-" + compactId.substring(20);
		return Optional.of(UUID.fromString(canonicalId));
	}
}