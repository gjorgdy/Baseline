package eu.hexasis.baseline.client.whitelist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Persists the last authenticated whitelist snapshot for use during relay outages. */
public final class WhitelistCache {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final long MAX_AGE_MILLIS = Duration.ofHours(1).toMillis();

	private final Path cacheFile;
	private final String serverId;
	private final String serverToken;
	private final Clock clock;
	private Set<UUID> allowedPlayers = Set.of();
	private long refreshedAtMillis = -1;

	public WhitelistCache(Path cacheFile, String serverId, String serverToken) {
		this(cacheFile, serverId, serverToken, Clock.systemUTC());
	}

	public WhitelistCache(Path cacheFile, String serverId, String serverToken, Clock clock) {
		this.cacheFile = cacheFile;
		this.serverId = serverId;
		this.serverToken = serverToken;
		this.clock = clock;
		load();
	}

	public synchronized boolean allows(UUID playerId) {
		return playerId != null && isFresh() && allowedPlayers.contains(playerId);
	}

	public synchronized boolean hasFreshSnapshot() {
		return isFresh();
	}

	public synchronized void replaceAllowlist(Set<UUID> playerIds) throws IOException {
		if (serverToken == null || serverToken.isBlank()) {
			throw new IllegalStateException("A server token is required to store an authenticated whitelist");
		}
		Set<UUID> snapshot = Set.copyOf(playerIds);
		long refreshedAt = clock.millis();
		String signature = signature(snapshot, refreshedAt);
		JsonObject cachedSnapshot = new JsonObject();
		cachedSnapshot.addProperty("server_id", serverId);
		cachedSnapshot.addProperty("refreshed_at", refreshedAt);
		JsonArray players = new JsonArray();
		new TreeSet<>(snapshot).forEach(playerId -> players.add(playerId.toString()));
		cachedSnapshot.add("player_uuids", players);
		cachedSnapshot.addProperty("signature", signature);

		allowedPlayers = snapshot;
		refreshedAtMillis = refreshedAt;
		Path parent = cacheFile.toAbsolutePath().normalize().getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Path temporaryFile = cacheFile.resolveSibling(cacheFile.getFileName() + ".tmp");
		Files.writeString(temporaryFile, GSON.toJson(cachedSnapshot), StandardCharsets.UTF_8);
		try {
			Files.move(temporaryFile, cacheFile, StandardCopyOption.ATOMIC_MOVE,
					StandardCopyOption.REPLACE_EXISTING);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(temporaryFile, cacheFile, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private void load() {
		if (serverToken == null || serverToken.isBlank() || Files.notExists(cacheFile)) {
			return;
		}
		try {
			JsonElement root = JsonParser.parseString(Files.readString(cacheFile, StandardCharsets.UTF_8));
			if (!root.isJsonObject()) {
				return;
			}
			JsonObject json = root.getAsJsonObject();
			String cachedServerId = requireString(json, "server_id");
			long refreshedAt = requireLong(json, "refreshed_at");
			JsonElement playerElement = json.get("player_uuids");
			if (!playerElement.isJsonArray()) {
				return;
			}
			Set<UUID> snapshot = new TreeSet<>();
			for (JsonElement element : playerElement.getAsJsonArray()) {
				if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
					return;
				}
				String value = element.getAsString();
				UUID playerId = UUID.fromString(value);
				if (!playerId.toString().equalsIgnoreCase(value)) {
					return;
				}
				snapshot.add(playerId);
			}
			String suppliedSignature = requireString(json, "signature");
			byte[] expected = signature(snapshot, refreshedAt).getBytes(StandardCharsets.US_ASCII);
			if (!serverId.equals(cachedServerId)
					|| !MessageDigest.isEqual(expected, suppliedSignature.getBytes(StandardCharsets.US_ASCII))) {
				return;
			}
			allowedPlayers = Set.copyOf(snapshot);
			refreshedAtMillis = refreshedAt;
		} catch (IOException | RuntimeException e) {
			allowedPlayers = Set.of();
			refreshedAtMillis = -1;
		}
	}

	private boolean isFresh() {
		long age = clock.millis() - refreshedAtMillis;
		return refreshedAtMillis >= 0 && age >= 0 && age <= MAX_AGE_MILLIS;
	}

	private String signature(Set<UUID> playerIds, long refreshedAt) {
		String payload = serverId + "\n" + refreshedAt + "\n"
				+ new TreeSet<>(playerIds).stream().map(UUID::toString)
						.collect(java.util.stream.Collectors.joining("\n"));
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(serverToken.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("HMAC-SHA256 is not available", e);
		}
	}

	private static String requireString(JsonObject json, String key) {
		JsonElement value = json.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Invalid cached whitelist field: " + key);
		}
		return value.getAsString();
	}

	private static long requireLong(JsonObject json, String key) {
		JsonElement value = json.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Invalid cached whitelist field: " + key);
		}
		return value.getAsLong();
	}
}