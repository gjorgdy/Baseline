package eu.hexasis.baseline.central;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

final class NicknameStore {
	private static final Pattern NICKNAME_PATTERN =
			Pattern.compile("[A-Za-z0-9_](?:[A-Za-z0-9_ ]{0,30}[A-Za-z0-9_])?");
	private static final String TEMPLATE = "{\n  \"nicknames\": {}\n}\n";

	private final Map<UUID, String> nicknames;

	private NicknameStore(Map<UUID, String> nicknames) {
		this.nicknames = Map.copyOf(nicknames);
	}

	static NicknameStore load(Path path) throws IOException {
		path = path.toAbsolutePath().normalize();
		if (Files.notExists(path)) {
			Path parent = path.toAbsolutePath().getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(path, TEMPLATE);
			System.out.println("Created nickname template at " + path.toAbsolutePath());
		}

		JsonObject root;
		try (Reader reader = Files.newBufferedReader(path)) {
			JsonElement parsed = JsonParser.parseReader(reader);
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Nickname file root must be a JSON object");
			}
			root = parsed.getAsJsonObject();
		} catch (RuntimeException e) {
			throw new IOException("Invalid nickname file " + path + ": " + e.getMessage(), e);
		}

		JsonElement nicknamesElement = root.get("nicknames");
		if (nicknamesElement == null || !nicknamesElement.isJsonObject()) {
			throw new IOException("Nickname file must contain a \"nicknames\" object");
		}
		Map<UUID, String> nicknames = new HashMap<>();
		for (Map.Entry<String, JsonElement> entry : nicknamesElement.getAsJsonObject().entrySet()) {
			UUID playerId;
			try {
				playerId = UUID.fromString(entry.getKey());
			} catch (IllegalArgumentException e) {
				throw new IOException("Invalid player UUID in nickname file: " + entry.getKey(), e);
			}
			if (!playerId.toString().equalsIgnoreCase(entry.getKey())) {
				throw new IOException("Player UUID must be canonical in nickname file: " + entry.getKey());
			}
			if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString()) {
				throw new IOException("Nickname for " + playerId + " must be a string");
			}
			String nickname = entry.getValue().getAsString();
			if (!NICKNAME_PATTERN.matcher(nickname).matches()) {
				throw new IOException("Nickname for " + playerId
						+ " must be 1-32 characters using letters, numbers, underscores, and spaces, "
						+ "with no leading or trailing spaces");
			}
			nicknames.put(playerId, nickname);
		}
		System.out.printf("Loaded %d nickname(s) from %s%n", nicknames.size(), path);
		return new NicknameStore(nicknames);
	}

	Map<UUID, String> all() {
		return nicknames;
	}

	String nicknameFor(UUID playerId, String fallback) {
		return nicknames.getOrDefault(playerId, fallback);
	}
}
