package eu.hexasis.baseline.client.nickname;

import eu.hexasis.baseline.protocol.BaselineRole;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class Registry {
	private static final String DEFAULT_ROLE_COLOR = "#FFFFFF";
	private static final ConcurrentMap<UUID, String> NICKNAMES = new ConcurrentHashMap<>();
	private static final ConcurrentMap<UUID, String> ROLE_COLORS = new ConcurrentHashMap<>();
	private static final ConcurrentMap<UUID, String> ORIGINAL_USERNAMES = new ConcurrentHashMap<>();
	private static final ConcurrentMap<UUID, List<BaselineRole>> ROLES = new ConcurrentHashMap<>();

	private Registry() {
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

	public static boolean setOriginalUsername(UUID playerId, String username) {
		return !Objects.equals(ORIGINAL_USERNAMES.put(playerId, username), username);
	}

	public static String originalUsernameFor(UUID playerId, String fallback) {
		return ORIGINAL_USERNAMES.getOrDefault(playerId, fallback);
	}

	public static boolean setRoleColor(UUID playerId, String roleColor) {
		if (roleColor != null && !roleColor.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Role color must use #RRGGBB format");
		}
		String normalizedColor = roleColor == null ? DEFAULT_ROLE_COLOR : roleColor.toUpperCase(java.util.Locale.ROOT);
		String previous;
		if (normalizedColor.equals(DEFAULT_ROLE_COLOR)) {
			previous = ROLE_COLORS.remove(playerId);
		} else {
			previous = ROLE_COLORS.put(playerId, normalizedColor);
		}
		return !Objects.equals(previous, ROLE_COLORS.get(playerId));
	}

	public static String roleColorFor(UUID playerId) {
		return ROLE_COLORS.getOrDefault(playerId, DEFAULT_ROLE_COLOR);
	}

	public static int roleColorValueFor(UUID playerId) {
		return Integer.parseInt(roleColorFor(playerId).substring(1), 16);
	}

	public static boolean setRoles(UUID playerId, List<BaselineRole> roles) {
		List<BaselineRole> replacement = List.copyOf(roles);
		return !Objects.equals(ROLES.put(playerId, replacement), replacement);
	}

	public static List<BaselineRole> rolesFor(UUID playerId) {
		return ROLES.getOrDefault(playerId, List.of());
	}

	public static Map<UUID, String> roleColorSnapshot() {
		return Map.copyOf(ROLE_COLORS);
	}

	public static int size() {
		return NICKNAMES.size();
	}

	public static Map<UUID, String> snapshot() {
		return Map.copyOf(NICKNAMES);
	}

	public static void clear() {
		NICKNAMES.clear();
		ROLE_COLORS.clear();
		ORIGINAL_USERNAMES.clear();
		ROLES.clear();
	}

	public static Set<UUID> retainOnlinePlayers(Set<UUID> onlinePlayerIds) {
		Set<UUID> cachedPlayerIds = ConcurrentHashMap.newKeySet();
		cachedPlayerIds.addAll(NICKNAMES.keySet());
		cachedPlayerIds.addAll(ROLE_COLORS.keySet());
		cachedPlayerIds.addAll(ORIGINAL_USERNAMES.keySet());
		cachedPlayerIds.addAll(ROLES.keySet());
		cachedPlayerIds.removeAll(onlinePlayerIds);
		for (UUID playerId : cachedPlayerIds) {
			NICKNAMES.remove(playerId);
			ROLE_COLORS.remove(playerId);
			ORIGINAL_USERNAMES.remove(playerId);
			ROLES.remove(playerId);
		}
		return Set.copyOf(cachedPlayerIds);
	}

	public static boolean remove(UUID playerId) {
		boolean changed = NICKNAMES.remove(playerId) != null;
		changed |= ROLE_COLORS.remove(playerId) != null;
		changed |= ORIGINAL_USERNAMES.remove(playerId) != null;
		changed |= ROLES.remove(playerId) != null;
		return changed;
	}
}
