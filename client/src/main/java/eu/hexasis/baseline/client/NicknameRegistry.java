package eu.hexasis.baseline.client;

import java.util.UUID;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class NicknameRegistry {
	private static final ConcurrentMap<UUID, String> NICKNAMES = new ConcurrentHashMap<>();

	private NicknameRegistry() {
	}

	public static boolean setNickname(UUID playerId, String nickname) {
		String previous;
		if (nickname.isEmpty()) {
			previous = NICKNAMES.remove(playerId);
		} else {
			previous = NICKNAMES.put(playerId, nickname);
		}
		return !Objects.equals(previous, nickname.isEmpty() ? null : nickname);
	}

	public static String nicknameFor(UUID playerId) {
		return NICKNAMES.get(playerId);
	}

	public static String displayNameFor(UUID playerId, String fallback) {
		return NICKNAMES.getOrDefault(playerId, fallback);
	}

	public static int size() {
		return NICKNAMES.size();
	}

	public static Map<UUID, String> snapshot() {
		return Map.copyOf(NICKNAMES);
	}

	public static void clear() {
		NICKNAMES.clear();
	}
}
