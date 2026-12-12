package eu.hexasis.baseline.client.whitelist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Persists authorized player profiles for use only while the relay is disconnected. */
public final class Cache {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path cacheFile;
	private Map<UUID, BaselinePlayerProfile> players = Map.of();

	public Cache(Path cacheFile) {
		this(cacheFile, null);
	}

	public Cache(Path cacheFile, Path legacyCacheFile) {
		this.cacheFile = cacheFile;
		migrateLegacyCache(legacyCacheFile);
		load();
	}

	public synchronized boolean allows(UUID playerId) {
		return playerId != null && players.containsKey(playerId);
	}

	public synchronized BaselinePlayerProfile player(UUID playerId) {
		return players.get(playerId);
	}

	public synchronized Set<UUID> allowedPlayers() {
		return Set.copyOf(players.keySet());
	}

	public synchronized Set<UUID> replacePlayers(List<BaselinePlayerProfile> profiles) throws IOException {
		Map<UUID, BaselinePlayerProfile> replacement = new LinkedHashMap<>();
		for (BaselinePlayerProfile profile : profiles) {
			validateProfile(profile);
			if (replacement.putIfAbsent(profile.uuid(), profile) != null) {
				throw new IllegalArgumentException("Player cache contains a duplicate UUID");
			}
		}
		Set<UUID> revokedPlayers = new HashSet<>(players.keySet());
		revokedPlayers.removeAll(replacement.keySet());
		players = Map.copyOf(replacement);
		persist();
		return Set.copyOf(revokedPlayers);
	}

	public synchronized void updatePlayer(BaselinePlayerProfile profile, boolean whitelisted) throws IOException {
		validateProfile(profile);
		Map<UUID, BaselinePlayerProfile> replacement = new LinkedHashMap<>(players);
		if (whitelisted) {
			replacement.put(profile.uuid(), profile);
		} else {
			replacement.remove(profile.uuid());
		}
		players = Map.copyOf(replacement);
		persist();
	}

	private void persist() throws IOException {
		JsonArray players = new JsonArray();
		new TreeMap<>(this.players).values().forEach(profile -> players.add(encodeProfile(profile)));
		Path parent = cacheFile.toAbsolutePath().normalize().getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Path temporaryFile = cacheFile.resolveSibling(cacheFile.getFileName() + ".tmp");
		Files.writeString(temporaryFile, GSON.toJson(players), StandardCharsets.UTF_8);
		try {
			Files.move(temporaryFile, cacheFile, StandardCopyOption.ATOMIC_MOVE,
					StandardCopyOption.REPLACE_EXISTING);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(temporaryFile, cacheFile, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private void load() {
		if (Files.notExists(cacheFile)) {
			return;
		}
		try {
			JsonElement root = JsonParser.parseString(Files.readString(cacheFile, StandardCharsets.UTF_8));
			if (!root.isJsonArray()) {
				return;
			}
			Map<UUID, BaselinePlayerProfile> loadedPlayers = new LinkedHashMap<>();
			for (JsonElement element : root.getAsJsonArray()) {
				if (!element.isJsonObject()) {
					return;
				}
				JsonObject json = element.getAsJsonObject();
				if (!json.has("nickname")) {
					return;
				}
				String uuidValue = requireString(json, "uuid");
				UUID uuid = UUID.fromString(uuidValue);
				BaselinePlayerProfile profile = new BaselinePlayerProfile(
						uuid, optionalString(json, "nickname"), requireString(json, "colour"));
				validateProfile(profile);
				if (!uuid.toString().equals(uuidValue) || loadedPlayers.putIfAbsent(uuid, profile) != null) {
					return;
				}
			}
			players = Map.copyOf(loadedPlayers);
		} catch (IOException | RuntimeException e) {
			players = Map.of();
		}
	}

	private void migrateLegacyCache(Path legacyCacheFile) {
		if (legacyCacheFile == null || cacheFile.toAbsolutePath().normalize()
				.equals(legacyCacheFile.toAbsolutePath().normalize())
				|| Files.exists(cacheFile) || Files.notExists(legacyCacheFile)) {
			return;
		}
		Path parent = cacheFile.toAbsolutePath().normalize().getParent();
		try {
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.move(legacyCacheFile, cacheFile);
		} catch (IOException e) {
			throw new IllegalStateException("Could not move the legacy Baseline player cache", e);
		}
	}

	private static JsonObject encodeProfile(BaselinePlayerProfile profile) {
		JsonObject json = new JsonObject();
		json.addProperty("uuid", profile.uuid().toString());
		if (profile.nickname() == null) {
			json.add("nickname", null);
		} else {
			json.addProperty("nickname", profile.nickname());
		}
		json.addProperty("colour", profile.colour());
		return json;
	}

	private static void validateProfile(BaselinePlayerProfile profile) {
		if (profile == null || profile.uuid() == null
				|| profile.nickname() != null && (profile.nickname().length() > 128
						|| profile.nickname().chars().anyMatch(Character::isISOControl))
				|| profile.colour() == null || !profile.colour().matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Invalid player cache profile");
		}
	}

	private static String requireString(JsonObject json, String key) {
		JsonElement value = json.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Invalid cached whitelist field: " + key);
		}
		return value.getAsString();
	}

	private static String optionalString(JsonObject json, String key) {
		JsonElement value = json.get(key);
		if (value == null || value.isJsonNull()) {
			return null;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Invalid player cache field: " + key);
		}
		return value.getAsString();
	}
}