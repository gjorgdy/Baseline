package eu.hexasis.baseline.protocol;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public final class BaselineProtocol {
	private static final int MAX_ROLE_COUNT = 32;
	public static final int VERSION = 5;
	public static final String GLOBAL_CHANNEL = "baseline/general";
	public static final String GLOBAL_COLOR_HEX = "#55FFFF";
	public static final String OFFLINE_COLOR_HEX = "#FF5555";
	public static final int MAX_FRAME_LENGTH = 16_384;
	public static final int SYNC_CHUNK_SIZE = 40;
	public static final int WHITELIST_SYNC_CHUNK_SIZE = 40;
	public static final int MAX_SYNC_CHUNKS = 1_000;
	public static final int MAX_MESSAGE_LENGTH = 2000;
	public static final int MAX_EVENT_TITLE_LENGTH = 256;
	public static final int MAX_EVENT_CONTENT_LENGTH = 2000;
	public static final int MAX_EVENT_IMAGE_URL_LENGTH = 2048;
	public static final int MAX_IMAGE_UPLOAD_BYTES = 8 * 1024 * 1024;
	public static final int MAX_IMAGE_UPLOAD_HEADER_LENGTH = 4096;
	public static final int MAX_IMAGE_UPLOAD_FRAME_BYTES = MAX_IMAGE_UPLOAD_BYTES
			+ MAX_IMAGE_UPLOAD_HEADER_LENGTH + Integer.BYTES + Byte.BYTES + Integer.BYTES;
	public static final int MAX_IMAGE_FILE_NAME_LENGTH = 128;
	public static final int MAX_IMAGE_CAPTION_LENGTH = MAX_MESSAGE_LENGTH;
	private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
			"image/png", "image/jpeg", "image/gif", "image/webp");
	private static final Pattern SAFE_IMAGE_FILE_NAME_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}");
	private static final Pattern SERVER_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
	private static final Gson GSON = new Gson();

	private BaselineProtocol() {
	}

	public record Frame(String type, JsonObject data, long timestamp) {
	}

	public static String frame(String type, Object data) {
		JsonObject envelope = new JsonObject();
		envelope.addProperty("version", VERSION);
		envelope.addProperty("type", type);
		envelope.add("data", GSON.toJsonTree(data));
		envelope.addProperty("timestamp", System.currentTimeMillis());
		return GSON.toJson(envelope);
	}

	public static Frame parseFrame(String json) {
		if (json.length() > MAX_FRAME_LENGTH) {
			throw new IllegalArgumentException("Frame is too long");
		}
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Frame must be a JSON object");
			}
			JsonObject envelope = parsed.getAsJsonObject();
			if (!envelope.has("version") || !envelope.get("version").isJsonPrimitive()
					|| !envelope.getAsJsonPrimitive("version").isNumber()
					|| envelope.get("version").getAsInt() != VERSION) {
				throw new IllegalArgumentException("Unsupported or missing protocol version");
			}
			String type = requireString(envelope, "type");
			if (!envelope.has("data") || !envelope.get("data").isJsonObject()) {
				throw new IllegalArgumentException("Frame data must be a JSON object");
			}
			if (!envelope.has("timestamp") || !envelope.get("timestamp").isJsonPrimitive()
					|| !envelope.getAsJsonPrimitive("timestamp").isNumber()) {
				throw new IllegalArgumentException("Frame timestamp must be a number");
			}
			return new Frame(type, envelope.getAsJsonObject("data"), envelope.get("timestamp").getAsLong());
		} catch (JsonParseException | NumberFormatException e) {
			throw new IllegalArgumentException("Malformed JSON frame", e);
		}
	}

	public static String requireString(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a string");
		}
		return value.getAsString();
	}

	public static String normalizeEscapedNewlines(String text) {
		return text.replace("\\n", "\n");
	}

	public static String encodeChat(BaselineChatMessage message) {
		JsonObject data = new JsonObject();
		data.addProperty("source_server_id", message.sourceServerId());
		data.addProperty("source_server_name", message.sourceServerName());
		data.addProperty("channel", message.channel());
		data.add("user", encodeUser(message.user()));
		data.addProperty("message", message.message());
		data.addProperty("source_platform", message.sourcePlatform());
		if (message.sourceUsername() != null) {
			data.addProperty("source_username", message.sourceUsername());
		}
		if (message.replyToNickname() != null) {
			data.addProperty("reply_to_nickname", message.replyToNickname());
		}
		if (message.replyToMessage() != null) {
			data.addProperty("reply_to_message", message.replyToMessage());
		}
		return frame("CHAT", data);
	}

	public static BaselineChatMessage decodeChat(String json) {
		return decodeChat(parseFrame(json));
	}

	public static BaselineChatMessage decodeChat(Frame frame) {
		if (!frame.type().equals("CHAT")) {
			throw new IllegalArgumentException("Expected a CHAT frame");
		}
		JsonObject data = frame.data();
		String sourceServerId = requireString(data, "source_server_id");
		String sourcePlatform = optionalString(data, "source_platform");
		return new BaselineChatMessage(
				sourceServerId,
				requireString(data, "source_server_name"),
				requireString(data, "channel"),
				decodeUser(requireObject(data, "user")),
				requireString(data, "message"),
				sourcePlatform == null ? (sourceServerId.equals("discord") ? "Discord" : "Minecraft") : sourcePlatform,
				optionalString(data, "source_username"),
				optionalString(data, "reply_to_nickname"),
				optionalString(data, "reply_to_message"));
	}

	public static String encodeServerStatus(BaselineServerStatus status) {
		validateServerStatus(status);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", status.serverId());
		data.addProperty("server_name", status.serverName());
		data.addProperty("uptime_seconds", status.uptimeSeconds());
		data.addProperty("max_players", status.maxPlayers());
		JsonArray players = new JsonArray();
		for (BaselineServerStatus.Player player : status.players()) {
			JsonObject playerData = new JsonObject();
			playerData.addProperty("id", player.id().toString());
			playerData.addProperty("username", player.username());
			players.add(playerData);
		}
		data.add("players", players);
		return frame("STATUS", data);
	}

	public static BaselineServerStatus decodeServerStatus(Frame frame) {
		if (!frame.type().equals("STATUS")) {
			throw new IllegalArgumentException("Expected a STATUS frame");
		}
		JsonObject data = frame.data();
		String serverId = requireString(data, serverStatusField(data, "server_id", "serverId"));
		String serverName = requireString(data, serverStatusField(data, "server_name", "serverName"));
		long uptimeSeconds = requireLong(data, serverStatusField(data, "uptime_seconds", "uptimeSeconds"));
		int maxPlayers = requireInt(data, serverStatusField(data, "max_players", "maxPlayers"));
		JsonElement playersElement = data.get("players");
		if (playersElement == null || !playersElement.isJsonArray()) {
			throw new IllegalArgumentException("Frame field 'players' must be an array");
		}
		List<BaselineServerStatus.Player> players = new ArrayList<>();
		for (JsonElement element : playersElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Status players must be objects");
			}
			JsonObject player = element.getAsJsonObject();
			String id = requireString(player, "id");
			UUID playerId;
			try {
				playerId = UUID.fromString(id);
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Status player ID must be a UUID", e);
			}
			if (!playerId.toString().equals(id)) {
				throw new IllegalArgumentException("Status player ID must be canonical");
			}
			players.add(new BaselineServerStatus.Player(playerId, requireString(player, "username")));
		}
		BaselineServerStatus status =
				new BaselineServerStatus(serverId, serverName, uptimeSeconds, maxPlayers, players);
		validateServerStatus(status);
		return status;
	}

	public static String encodePlayerPresence(BaselineOnlinePlayer player, boolean online) {
		validateOnlinePlayer(player);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", player.serverId());
		data.addProperty("player_uuid", player.playerId().toString());
		data.addProperty("username", player.username());
		data.addProperty("online", online);
		return frame("PLAYER_PRESENCE", data);
	}

	public static BaselinePlayerPresence decodePlayerPresence(Frame frame) {
		if (!frame.type().equals("PLAYER_PRESENCE")) {
			throw new IllegalArgumentException("Expected a PLAYER_PRESENCE frame");
		}
		JsonObject data = frame.data();
		JsonElement online = data.get("online");
		if (online == null || !online.isJsonPrimitive() || !online.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Frame field 'online' must be a boolean");
		}
		BaselineOnlinePlayer player = new BaselineOnlinePlayer(
				requireString(data, "server_id"),
				requireCanonicalUuid(data, "player_uuid"),
				requireString(data, "username"));
		validateOnlinePlayer(player);
		return new BaselinePlayerPresence(player, online.getAsBoolean());
	}

	public static String encodeSyncChunk(BaselineSyncChunk chunk) {
		validateSyncChunk(chunk);
		JsonObject data = new JsonObject();
		data.addProperty("snapshot_id", chunk.snapshotId());
		data.addProperty("chunk_index", chunk.chunkIndex());
		data.addProperty("chunk_count", chunk.chunkCount());
		JsonArray onlinePlayers = new JsonArray();
		chunk.onlinePlayers().forEach(player -> onlinePlayers.add(encodeOnlinePlayer(player)));
		data.add("online_players", onlinePlayers);
		JsonArray mentionUsers = new JsonArray();
		chunk.mentionUsers().forEach(user -> mentionUsers.add(encodeUser(user)));
		data.add("mention_users", mentionUsers);
		return frame("SYNC", data);
	}

	public static String encodeMentionSnapshot(
			String snapshotId, int chunkIndex, int chunkCount, List<BaselineUser> users) {
		JsonObject data = new JsonObject();
		data.addProperty("snapshot_id", snapshotId);
		data.addProperty("chunk_index", chunkIndex);
		data.addProperty("chunk_count", chunkCount);
		JsonArray userArray = new JsonArray();
		users.forEach(user -> userArray.add(encodeUser(user)));
		data.add("users", userArray);
		return frame("MENTION_SYNC", data);
	}

	public static BaselineSyncChunk decodeSyncChunk(Frame frame) {
		if (!frame.type().equals("SYNC")) {
			throw new IllegalArgumentException("Expected a SYNC frame");
		}
		JsonObject data = frame.data();
		JsonElement playersElement = data.get("online_players");
		JsonElement usersElement = data.get("mention_users");
		if (playersElement == null || !playersElement.isJsonArray()) {
			throw new IllegalArgumentException("Sync online_players must be an array");
		}
		if (usersElement == null || !usersElement.isJsonArray()) {
			throw new IllegalArgumentException("Sync mention_users must be an array");
		}
		List<BaselineOnlinePlayer> onlinePlayers = new ArrayList<>();
		for (JsonElement element : playersElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Sync online players must be objects");
			}
			onlinePlayers.add(decodeOnlinePlayer(element.getAsJsonObject()));
		}
		List<BaselineUser> mentionUsers = new ArrayList<>();
		for (JsonElement element : usersElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Sync mention users must be objects");
			}
			mentionUsers.add(decodeUser(element.getAsJsonObject()));
		}
		BaselineSyncChunk chunk = new BaselineSyncChunk(
				requireString(data, "snapshot_id"),
				requireInt(data, "chunk_index"),
				requireInt(data, "chunk_count"),
				onlinePlayers,
				mentionUsers);
		validateSyncChunk(chunk);
		return chunk;
	}

	public static String encodeUserSubscription(String type, UUID playerId) {
		if (type == null || (!type.equals("USER_SUBSCRIBE") && !type.equals("USER_UNSUBSCRIBE"))) {
			throw new IllegalArgumentException("User subscription frame type is invalid");
		}
		if (playerId == null) {
			throw new IllegalArgumentException("User subscription player ID must not be null");
		}
		return frame(type, Map.of("player_uuid", playerId.toString()));
	}

	public static UUID decodeUserSubscription(Frame frame) {
		if (!frame.type().equals("USER_SUBSCRIBE") && !frame.type().equals("USER_UNSUBSCRIBE")) {
			throw new IllegalArgumentException("Expected a user subscription frame");
		}
		return requireCanonicalUuid(frame.data(), "player_uuid");
	}

	/** Encodes a request for the current profile and whitelist decision for one login attempt. */
	public static String encodePlayerLoginRequest(BaselinePlayerLoginRequest request) {
		validatePlayerLoginRequest(request);
		return frame("PLAYER_LOGIN_CHECK", Map.of(
				"request_id", request.requestId().toString(),
				"player_uuid", request.playerId().toString(),
				"username", request.username()));
	}

	/** Decodes and validates a login-attempt lookup request. */
	public static BaselinePlayerLoginRequest decodePlayerLoginRequest(Frame frame) {
		if (!frame.type().equals("PLAYER_LOGIN_CHECK")) {
			throw new IllegalArgumentException("Expected a PLAYER_LOGIN_CHECK frame");
		}
		BaselinePlayerLoginRequest request = new BaselinePlayerLoginRequest(
				requireCanonicalUuid(frame.data(), "request_id"),
				requireCanonicalUuid(frame.data(), "player_uuid"),
				requireString(frame.data(), "username"));
		validatePlayerLoginRequest(request);
		return request;
	}

	/** Encodes the current profile and access result for a login-attempt lookup. */
	public static String encodePlayerLoginResult(BaselinePlayerLoginResult result) {
		validatePlayerLoginResult(result);
		JsonObject data = new JsonObject();
		data.addProperty("request_id", result.requestId().toString());
		data.addProperty("player_uuid", result.playerId().toString());
		data.addProperty("username", result.username());
		if (result.nickname() == null) {
			data.add("nickname", null);
		} else {
			data.addProperty("nickname", result.nickname());
		}
		data.addProperty("colour", result.colour());
		data.addProperty("whitelisted", result.whitelisted());
		encodeRoles(data, result.roles());
		return frame("PLAYER_LOGIN_RESULT", data);
	}

	/** Decodes and validates a login-attempt lookup result. */
	public static BaselinePlayerLoginResult decodePlayerLoginResult(Frame frame) {
		if (!frame.type().equals("PLAYER_LOGIN_RESULT")) {
			throw new IllegalArgumentException("Expected a PLAYER_LOGIN_RESULT frame");
		}
		JsonElement whitelistedElement = frame.data().get("whitelisted");
		if (whitelistedElement == null || !whitelistedElement.isJsonPrimitive()
				|| !whitelistedElement.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Login result field 'whitelisted' must be a boolean");
		}
		BaselinePlayerLoginResult result = new BaselinePlayerLoginResult(
				requireCanonicalUuid(frame.data(), "request_id"),
				requireCanonicalUuid(frame.data(), "player_uuid"),
				requireString(frame.data(), "username"),
				optionalString(frame.data(), "nickname"),
				requireString(frame.data(), "colour"),
				whitelistedElement.getAsBoolean(), decodeRoles(frame.data()));
		validatePlayerLoginResult(result);
		return result;
	}

	/** Encodes a complete chunk of authorized-player profile data. */
	public static String encodeWhitelistSnapshot(BaselineWhitelistSnapshot snapshot) {
		validateWhitelistSnapshot(snapshot);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", snapshot.serverId());
		data.addProperty("snapshot_id", snapshot.snapshotId());
		data.addProperty("chunk_index", snapshot.chunkIndex());
		data.addProperty("chunk_count", snapshot.chunkCount());
		JsonArray players = new JsonArray();
		snapshot.players().forEach(profile -> players.add(encodePlayerProfile(profile)));
		data.add("players", players);
		return frame("WHITELIST_SYNC", data);
	}

	/** Decodes and validates one authorized-player profile snapshot chunk. */
	public static BaselineWhitelistSnapshot decodeWhitelistSnapshot(Frame frame) {
		if (!frame.type().equals("WHITELIST_SYNC")) {
			throw new IllegalArgumentException("Expected a WHITELIST_SYNC frame");
		}
		JsonElement playersElement = frame.data().get("players");
		if (playersElement == null || !playersElement.isJsonArray()) {
			throw new IllegalArgumentException("Whitelist snapshot players must be an array");
		}
		List<BaselinePlayerProfile> players = new ArrayList<>();
		for (JsonElement element : playersElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Whitelist snapshot profiles must be objects");
			}
			JsonObject profile = element.getAsJsonObject();
			BaselinePlayerProfile decoded = new BaselinePlayerProfile(
					requireCanonicalUuid(profile, "uuid"), optionalString(profile, "nickname"),
					requireString(profile, "colour"));
			validatePlayerProfile(decoded);
			players.add(decoded);
		}
		BaselineWhitelistSnapshot snapshot = new BaselineWhitelistSnapshot(
				requireString(frame.data(), "server_id"),
				requireString(frame.data(), "snapshot_id"),
				requireInt(frame.data(), "chunk_index"),
				requireInt(frame.data(), "chunk_count"), players);
		validateWhitelistSnapshot(snapshot);
		return snapshot;
	}

	private static JsonObject encodePlayerProfile(BaselinePlayerProfile profile) {
		validatePlayerProfile(profile);
		JsonObject data = new JsonObject();
		data.addProperty("uuid", profile.uuid().toString());
		if (profile.nickname() == null) {
			data.add("nickname", null);
		} else {
			data.addProperty("nickname", profile.nickname());
		}
		data.addProperty("colour", profile.colour());
		return data;
	}

	public static String encodeUserUpdate(BaselineUserUpdate update) {
		validateUserUpdate(update);
		JsonObject data = new JsonObject();
		data.addProperty("player_uuid", update.playerId().toString());
		data.addProperty("username", update.username());
		if (update.nickname() == null) {
			data.add("nickname", null);
		} else {
			data.addProperty("nickname", update.nickname());
		}
		data.addProperty("role_color", update.roleColor());
		encodeRoles(data, update.roles());
		return frame("USER_UPDATE", data);
	}

	public static BaselineUserUpdate decodeUserUpdate(Frame frame) {
		if (!frame.type().equals("USER_UPDATE")) {
			throw new IllegalArgumentException("Expected a USER_UPDATE frame");
		}
		JsonObject data = frame.data();
		BaselineUserUpdate update = new BaselineUserUpdate(
				requireCanonicalUuid(data, "player_uuid"),
				requireString(data, "username"),
				optionalString(data, "nickname"),
				requireString(data, "role_color"),
				decodeRoles(data));
		validateUserUpdate(update);
		return update;
	}

	private static JsonObject encodeOnlinePlayer(BaselineOnlinePlayer player) {
		validateOnlinePlayer(player);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", player.serverId());
		data.addProperty("player_uuid", player.playerId().toString());
		data.addProperty("username", player.username());
		return data;
	}

	private static BaselineOnlinePlayer decodeOnlinePlayer(JsonObject data) {
		BaselineOnlinePlayer player = new BaselineOnlinePlayer(
				requireString(data, "server_id"),
				requireCanonicalUuid(data, "player_uuid"),
				requireString(data, "username"));
		validateOnlinePlayer(player);
		return player;
	}

	private static void validateSyncChunk(BaselineSyncChunk chunk) {
		if (chunk == null) {
			throw new IllegalArgumentException("Sync chunk must not be null");
		}
		try {
			UUID snapshotId = UUID.fromString(chunk.snapshotId());
			if (!snapshotId.toString().equalsIgnoreCase(chunk.snapshotId())) {
				throw new IllegalArgumentException("Sync snapshot ID must be canonical");
			}
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Sync snapshot ID must be a UUID", e);
		}
		if (chunk.chunkCount() < 1 || chunk.chunkCount() > MAX_SYNC_CHUNKS
				|| chunk.chunkIndex() < 0 || chunk.chunkIndex() >= chunk.chunkCount()) {
			throw new IllegalArgumentException("Sync chunk index or count is invalid");
		}
		if (chunk.onlinePlayers().size() > SYNC_CHUNK_SIZE
				|| chunk.mentionUsers().size() > SYNC_CHUNK_SIZE) {
			throw new IllegalArgumentException("Sync chunk contains too many entries");
		}
		chunk.onlinePlayers().forEach(BaselineProtocol::validateOnlinePlayer);
		chunk.mentionUsers().forEach(BaselineProtocol::encodeUser);
	}

	private static void validateUserUpdate(BaselineUserUpdate update) {
		if (update == null || update.playerId() == null) {
			throw new IllegalArgumentException("User update player ID must not be null");
		}
		if (update.username() == null || update.username().isBlank() || update.username().length() > 128
				|| update.username().chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("User update username must be 1-128 non-blank characters");
		}
		if (update.nickname() != null && (update.nickname().length() > 128
				|| update.nickname().chars().anyMatch(Character::isISOControl))) {
			throw new IllegalArgumentException("User update nickname must be at most 128 characters");
		}
		if (update.roleColor() == null || !update.roleColor().matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("User update role color must use #RRGGBB format");
		}
		validateRoles(update.roles());
	}

	private static void validatePlayerLoginRequest(BaselinePlayerLoginRequest request) {
		if (request == null || request.requestId() == null || request.playerId() == null) {
			throw new IllegalArgumentException("Player login request IDs must not be null");
		}
		validateMinecraftUsername(request.username());
	}

	private static void validatePlayerLoginResult(BaselinePlayerLoginResult result) {
		if (result == null || result.requestId() == null || result.playerId() == null) {
			throw new IllegalArgumentException("Player login result IDs must not be null");
		}
		validateMinecraftUsername(result.username());
		validateNickname(result.nickname());
		validateColour(result.colour());
		validateRoles(result.roles());
	}

	private static void encodeRoles(JsonObject data, List<BaselineRole> roles) {
		JsonArray encodedRoles = new JsonArray();
		for (BaselineRole role : roles) {
			JsonObject encodedRole = new JsonObject();
			if (role.serverId() == null) {
				encodedRole.add("server_id", null);
			} else {
				encodedRole.addProperty("server_id", role.serverId());
			}
			encodedRole.addProperty("role_id", role.roleId());
			encodedRoles.add(encodedRole);
		}
		data.add("roles", encodedRoles);
	}

	private static List<BaselineRole> decodeRoles(JsonObject data) {
		JsonElement rolesElement = data.get("roles");
		if (rolesElement == null || !rolesElement.isJsonArray()) {
			throw new IllegalArgumentException("Frame field 'roles' must be an array");
		}
		List<BaselineRole> roles = new ArrayList<>();
		for (JsonElement element : rolesElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Role entries must be objects");
			}
			JsonObject role = element.getAsJsonObject();
			roles.add(new BaselineRole(optionalString(role, "server_id"), requireString(role, "role_id")));
		}
		validateRoles(roles);
		return List.copyOf(roles);
	}

	private static void validateRoles(List<BaselineRole> roles) {
		if (roles == null || roles.size() > MAX_ROLE_COUNT) {
			throw new IllegalArgumentException("Role list must contain at most " + MAX_ROLE_COUNT + " entries");
		}
		Set<BaselineRole> uniqueRoles = new java.util.HashSet<>();
		for (BaselineRole role : roles) {
			if (role == null || role.roleId() == null || role.roleId().isBlank() || role.roleId().length() > 128
					|| role.roleId().chars().anyMatch(Character::isISOControl)
					|| role.serverId() != null && !isValidServerId(role.serverId())
					|| !uniqueRoles.add(role)) {
				throw new IllegalArgumentException("Role entry is invalid or duplicated");
			}
		}
	}

	private static void validateWhitelistSnapshot(BaselineWhitelistSnapshot snapshot) {
		if (snapshot == null || snapshot.serverId() == null || !isValidServerId(snapshot.serverId())) {
			throw new IllegalArgumentException("Whitelist snapshot server ID is invalid");
		}
		validateSnapshotId(snapshot.snapshotId());
		if (snapshot.chunkCount() < 1 || snapshot.chunkCount() > 1_000
				|| snapshot.chunkIndex() < 0 || snapshot.chunkIndex() >= snapshot.chunkCount()
				|| snapshot.players().size() > WHITELIST_SYNC_CHUNK_SIZE) {
			throw new IllegalArgumentException("Whitelist snapshot chunk index, count, or size is invalid");
		}
		Set<UUID> playerIds = new java.util.HashSet<>();
		for (BaselinePlayerProfile profile : snapshot.players()) {
			validatePlayerProfile(profile);
			if (!playerIds.add(profile.uuid())) {
				throw new IllegalArgumentException("Whitelist snapshot contains a duplicate player UUID");
			}
		}
	}

	private static void validateSnapshotId(String snapshotId) {
		if (snapshotId == null) {
			throw new IllegalArgumentException("Whitelist snapshot ID must be a UUID");
		}
		try {
			UUID parsed = UUID.fromString(snapshotId);
			if (!parsed.toString().equals(snapshotId)) {
				throw new IllegalArgumentException("Whitelist snapshot ID must be canonical");
			}
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Whitelist snapshot ID must be a canonical UUID", e);
		}
	}

	private static void validatePlayerProfile(BaselinePlayerProfile profile) {
		if (profile == null || profile.uuid() == null) {
			throw new IllegalArgumentException("Player profile UUID must not be null");
		}
		validateNickname(profile.nickname());
		validateColour(profile.colour());
	}

	private static void validateMinecraftUsername(String username) {
		if (username == null || username.isBlank() || username.length() > 128
				|| username.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Minecraft username must be 1-128 non-blank characters");
		}
	}

	private static void validateNickname(String nickname) {
		if (nickname != null && (nickname.length() > 128
				|| nickname.chars().anyMatch(Character::isISOControl))) {
			throw new IllegalArgumentException("Player nickname must be at most 128 characters");
		}
	}

	private static void validateColour(String colour) {
		if (colour == null || !colour.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Player colour must use #RRGGBB format");
		}
	}

	public static String encodePrivateMessageRequest(BaselinePrivateMessageRequest request) {
		validatePrivateMessageRequest(request);
		JsonObject data = new JsonObject();
		data.addProperty("sender_uuid", request.senderId().toString());
		data.addProperty("recipient_name", request.recipientName());
		data.addProperty("message", request.message());
		return frame("PRIVATE_MESSAGE", data);
	}

	public static BaselinePrivateMessageRequest decodePrivateMessageRequest(Frame frame) {
		if (!frame.type().equals("PRIVATE_MESSAGE")) {
			throw new IllegalArgumentException("Expected a PRIVATE_MESSAGE frame");
		}
		BaselinePrivateMessageRequest request = new BaselinePrivateMessageRequest(
				requireCanonicalUuid(frame.data(), "sender_uuid"),
				requireString(frame.data(), "recipient_name"),
				requireString(frame.data(), "message"));
		validatePrivateMessageText(request.message());
		return request;
	}

	public static String encodePrivateMessage(BaselinePrivateMessage message) {
		validatePrivateMessage(message);
		JsonObject data = new JsonObject();
		data.addProperty("sender_uuid", message.senderId().toString());
		data.addProperty("sender_name", message.senderName());
		data.addProperty("recipient_uuid", message.recipientId().toString());
		data.addProperty("recipient_name", message.recipientName());
		data.addProperty("message", message.message());
		data.addProperty("source_server_name", message.sourceServerName());
		return frame("PRIVATE_MESSAGE_DELIVER", data);
	}

	public static BaselinePrivateMessage decodePrivateMessage(Frame frame) {
		if (!frame.type().equals("PRIVATE_MESSAGE_DELIVER")) {
			throw new IllegalArgumentException("Expected a PRIVATE_MESSAGE_DELIVER frame");
		}
		BaselinePrivateMessage message = new BaselinePrivateMessage(
				requireCanonicalUuid(frame.data(), "sender_uuid"),
				requireString(frame.data(), "sender_name"),
				requireCanonicalUuid(frame.data(), "recipient_uuid"),
				requireString(frame.data(), "recipient_name"),
				requireString(frame.data(), "message"),
				optionalString(frame.data(), "source_server_name"));
		validatePrivateMessage(message);
		return message;
	}

	public static String encodePrivateMessageResult(BaselinePrivateMessageResult result) {
		validatePrivateMessageResult(result);
		JsonObject data = new JsonObject();
		data.addProperty("sender_uuid", result.senderId().toString());
		if (result.recipientId() == null) {
			data.add("recipient_uuid", null);
		} else {
			data.addProperty("recipient_uuid", result.recipientId().toString());
		}
		if (result.recipientName() == null) {
			data.add("recipient_name", null);
		} else {
			data.addProperty("recipient_name", result.recipientName());
		}
		if (result.privateMessage() == null) {
			data.add("private_message", null);
		} else {
			data.addProperty("private_message", result.privateMessage());
		}
		data.addProperty("source_server_name", result.sourceServerName());
		data.addProperty("status", result.status());
		data.addProperty("message", result.message());
		return frame("PRIVATE_MESSAGE_RESULT", data);
	}

	public static BaselinePrivateMessageResult decodePrivateMessageResult(Frame frame) {
		if (!frame.type().equals("PRIVATE_MESSAGE_RESULT")) {
			throw new IllegalArgumentException("Expected a PRIVATE_MESSAGE_RESULT frame");
		}
		BaselinePrivateMessageResult result = new BaselinePrivateMessageResult(
				requireCanonicalUuid(frame.data(), "sender_uuid"),
				optionalCanonicalUuid(frame.data(), "recipient_uuid"),
				optionalString(frame.data(), "recipient_name"),
				optionalString(frame.data(), "private_message"),
				optionalString(frame.data(), "source_server_name"),
				requireString(frame.data(), "status"),
				requireString(frame.data(), "message"));
		validatePrivateMessageResult(result);
		return result;
	}

	public static boolean isValidPrivateMessageTarget(String target) {
		if (target == null || target.isBlank() || target.length() > 128
				|| target.chars().anyMatch(character -> Character.isWhitespace(character)
						|| Character.isISOControl(character))) {
			return false;
		}
		int separator = target.indexOf('@');
		if (separator == -1) {
			return true;
		}
		return separator > 0 && separator == target.lastIndexOf('@')
				&& isValidServerId(target.substring(separator + 1));
	}

	private static UUID requireCanonicalUuid(JsonObject data, String key) {
		String value = requireString(data, key);
		UUID uuid;
		try {
			uuid = UUID.fromString(value);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a UUID", e);
		}
		if (!uuid.toString().equals(value)) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be canonical");
		}
		return uuid;
	}

	private static UUID optionalCanonicalUuid(JsonObject data, String key) {
		if (!data.has(key) || data.get(key).isJsonNull()) {
			return null;
		}
		return requireCanonicalUuid(data, key);
	}

	private static void validateOnlinePlayer(BaselineOnlinePlayer player) {
		if (player == null || !isValidServerId(player.serverId()) || player.playerId() == null
				|| !isValidDisplayName(player.username())) {
			throw new IllegalArgumentException("Online player identity is invalid");
		}
	}

	private static void validatePrivateMessageRequest(BaselinePrivateMessageRequest request) {
		if (request == null || request.senderId() == null
				|| !isValidPrivateMessageTarget(request.recipientName())) {
			throw new IllegalArgumentException("Private message sender or recipient is invalid");
		}
		validatePrivateMessageText(request.message());
	}

	private static void validatePrivateMessage(BaselinePrivateMessage message) {
		if (message == null || message.senderId() == null || message.recipientId() == null
				|| !isValidDisplayName(message.senderName()) || !isValidDisplayName(message.recipientName())
				|| (message.sourceServerName() != null && !isValidDisplayName(message.sourceServerName()))) {
			throw new IllegalArgumentException("Private message identity is invalid");
		}
		validatePrivateMessageText(message.message());
	}

	private static void validatePrivateMessageResult(BaselinePrivateMessageResult result) {
		if (result == null || result.senderId() == null
				|| (result.recipientId() != null && result.recipientName() == null)
				|| (result.recipientName() != null && !isValidDisplayName(result.recipientName()))
				|| (result.privateMessage() != null && !isValidPrivateMessageTextValue(result.privateMessage()))
				|| (result.privateMessage() != null
						&& (!"sent".equals(result.status()) || result.recipientName() == null))
				|| (result.sourceServerName() != null && !isValidDisplayName(result.sourceServerName()))
				|| result.status() == null
				|| !Set.of("sent", "unavailable", "ambiguous", "invalid_target", "invalid_sender")
						.contains(result.status())
				|| result.message() == null || result.message().isBlank() || result.message().length() > 256) {
			throw new IllegalArgumentException("Private message result is invalid");
		}
	}

	private static boolean isValidPrivateMessageTextValue(String message) {
		return !message.isBlank() && message.length() <= MAX_MESSAGE_LENGTH;
	}

	private static boolean isValidDisplayName(String name) {
		return name != null && !name.isBlank() && name.length() <= 128
				&& name.chars().noneMatch(Character::isISOControl);
	}

	private static void validatePrivateMessageText(String message) {
		if (message == null || message.isBlank() || message.length() > MAX_MESSAGE_LENGTH) {
			throw new IllegalArgumentException("Private message must be 1-2000 non-blank characters");
		}
	}

	private static String serverStatusField(JsonObject data, String field, String legacyField) {
		if (data.has(field) && data.has(legacyField)) {
			throw new IllegalArgumentException(
					"Frame fields '" + field + "' and '" + legacyField + "' cannot both be present");
		}
		return data.has(field) ? field : legacyField;
	}

	private static void validateServerStatus(BaselineServerStatus status) {
		if (!isValidServerId(status.serverId())) {
			throw new IllegalArgumentException("Status server ID is invalid");
		}
		if (status.serverName() == null || status.serverName().isBlank() || status.serverName().length() > 128) {
			throw new IllegalArgumentException("Status server name must be 1-128 characters");
		}
		if (status.uptimeSeconds() < 0 || status.maxPlayers() < 0) {
			throw new IllegalArgumentException("Status uptime, player count, or maximum player count is invalid");
		}
		for (BaselineServerStatus.Player player : status.players()) {
			if (player.id() == null || player.username() == null
					|| player.username().isBlank() || player.username().length() > 128) {
				throw new IllegalArgumentException("Status player identity is invalid");
			}
		}
	}

	private static long requireLong(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a number");
		}
		try {
			String number = value.getAsString();
			if (!number.matches("-?(0|[1-9][0-9]*)")) {
				throw new IllegalArgumentException("Frame field '" + key + "' must be an integer");
			}
			return Long.parseLong(number);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be an integer", e);
		}
	}

	private static int requireInt(JsonObject data, String key) {
		long value = requireLong(data, key);
		if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
			throw new IllegalArgumentException("Frame field '" + key + "' is out of range");
		}
		return (int) value;
	}

	public static JsonObject encodeUser(BaselineUser user) {
		JsonObject data = new JsonObject();
		data.addProperty("id", user.id().toString());
		if (user.nickname() == null) {
			data.add("nickname", null);
		} else {
			data.addProperty("nickname", user.nickname());
		}
		if (user.roleColor() == null) {
			data.add("role_color", null);
		} else {
			data.addProperty("role_color", user.roleColor());
		}
		JsonObject links = new JsonObject();
		user.links().forEach(links::addProperty);
		data.add("links", links);
		return data;
	}

	public static BaselineUser decodeUser(JsonObject data) {
		String id = requireString(data, "id");
		UUID userId;
		try {
			userId = UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("User ID must be a UUID", e);
		}
		if (!userId.toString().equalsIgnoreCase(id)) {
			throw new IllegalArgumentException("User ID must be canonical");
		}
		String nickname = optionalString(data, "nickname");
		String roleColor = optionalString(data, "role_color");
		if (roleColor != null && !roleColor.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("User role color must use #RRGGBB format");
		}
		JsonObject linksObject = requireObject(data, "links");
		Map<String, String> links = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> entry : linksObject.entrySet()) {
			if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("User link values must be strings");
			}
			links.put(entry.getKey(), entry.getValue().getAsString());
		}
		return new BaselineUser(userId, nickname, links, roleColor);
	}

	private static JsonObject requireObject(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || !value.isJsonObject()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be an object");
		}
		return value.getAsJsonObject();
	}

	public static String encodeEvent(BaselineEvent event) {
		JsonObject data = new JsonObject();
		data.addProperty("source_server_id", event.sourceServerId());
		data.addProperty("source_server_name", event.sourceServerName());
		data.addProperty("channel", event.channel());
		data.addProperty("color", event.color());
		data.addProperty("title", event.title());
		data.addProperty("icon", event.icon());
		data.addProperty("image", event.image());
		data.addProperty("content", event.content());
		data.addProperty("author", event.author());
		if (event.authorColor() == null) {
			data.add("author_color", null);
		} else {
			data.addProperty("author_color", event.authorColor());
		}
		return frame("EVENT", data);
	}

	public static BaselineEvent decodeEvent(String json) {
		return decodeEvent(parseFrame(json));
	}

	public static BaselineEvent decodeEvent(Frame frame) {
		if (!frame.type().equals("EVENT")) {
			throw new IllegalArgumentException("Expected an EVENT frame");
		}
		JsonObject data = frame.data();
		JsonElement color = data.get("color");
		if (color == null || !color.isJsonPrimitive() || !color.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Frame field 'color' must be an integer");
		}
		int rgb;
		try {
			rgb = color.getAsBigDecimal().intValueExact();
		} catch (ArithmeticException | NumberFormatException e) {
			throw new IllegalArgumentException("Frame field 'color' must be an integer", e);
		}
		BaselineEvent event = new BaselineEvent(
				requireString(data, "source_server_id"),
				requireString(data, "source_server_name"),
				requireString(data, "channel"),
				rgb,
				requireString(data, "title"),
				optionalString(data, "icon"),
				optionalString(data, "image"),
				optionalString(data, "content"),
				optionalString(data, "author"),
				optionalInt(data, "author_color"));
		validateEvent(event);
		return event;
	}

	public static void validateEvent(BaselineEvent event) {
		if (!isValidServerId(event.sourceServerId())) {
			throw new IllegalArgumentException("Event source server ID is invalid");
		}
		if (event.sourceServerName().isBlank() || event.sourceServerName().length() > 128) {
			throw new IllegalArgumentException("Event source server name must be 1-128 characters");
		}
		if (event.color() < 0 || event.color() > 0xFFFFFF) {
			throw new IllegalArgumentException("Event color must be an RGB value from 0 to 16777215");
		}
		if (event.title().isBlank() || event.title().length() > MAX_EVENT_TITLE_LENGTH) {
			throw new IllegalArgumentException("Event title must be 1-256 characters");
		}
		if (event.content() != null && event.content().length() > MAX_EVENT_CONTENT_LENGTH) {
			throw new IllegalArgumentException("Event content must be at most 2000 characters");
		}
		if (event.author() != null
				&& (event.author().isBlank() || event.author().length() > MAX_EVENT_TITLE_LENGTH)) {
			throw new IllegalArgumentException("Event author must be 1-256 non-blank characters");
		}
		if (event.authorColor() != null && (event.authorColor() < 0 || event.authorColor() > 0xFFFFFF)) {
			throw new IllegalArgumentException("Event author color must be an RGB value from 0 to 16777215");
		}
		validateImageUrl(event.icon(), "icon");
		validateImageUrl(event.image(), "image");
	}

	private static Integer optionalInt(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || value.isJsonNull()) {
			return null;
		}
		return requireInt(data, key);
	}

	public static void validateImageUrl(String url, String field) {
		if (url == null) {
			return;
		}
		if (url.isBlank() || url.length() > MAX_EVENT_IMAGE_URL_LENGTH) {
			throw new IllegalArgumentException("Event " + field + " URL must be 1-2048 characters");
		}
		try {
			URI uri = new URI(url);
			String scheme = uri.getScheme();
			if (!uri.isAbsolute() || uri.getHost() == null
					|| (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
				throw new IllegalArgumentException("Event " + field + " must be an HTTP(S) URL");
			}
		} catch (URISyntaxException e) {
			throw new IllegalArgumentException("Event " + field + " must be an HTTP(S) URL", e);
		}
	}

	public static void validateImageUploadMetadata(
			String channel,
			BaselineUser user,
			String fileName,
			String contentType,
			String caption,
			int byteLength) {
		if (channel == null || channel.isBlank() || channel.length() > 256
				|| channel.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Image upload channel is invalid");
		}
		if (user == null || user.id() == null || user.minecraftUuid() == null) {
			throw new IllegalArgumentException("Image upload must identify a Minecraft player");
		}
		validateImageFileMetadata(fileName, contentType, caption, byteLength);
	}

	public static void validateImageFileMetadata(String fileName, String contentType, String caption, int byteLength) {
		if (fileName == null || fileName.length() > MAX_IMAGE_FILE_NAME_LENGTH
				|| !SAFE_IMAGE_FILE_NAME_PATTERN.matcher(fileName).matches()) {
			throw new IllegalArgumentException("Image upload filename is invalid");
		}
		if (contentType == null || !ALLOWED_IMAGE_CONTENT_TYPES.contains(contentType)) {
			throw new IllegalArgumentException("Image upload content type is not supported");
		}
		String extension = switch (contentType) {
			case "image/png" -> ".png";
			case "image/jpeg" -> ".jpg";
			case "image/gif" -> ".gif";
			case "image/webp" -> ".webp";
			default -> throw new IllegalArgumentException("Image upload content type is not supported");
		};
		if (!fileName.toLowerCase(Locale.ROOT).endsWith(extension)) {
			throw new IllegalArgumentException("Image upload filename extension does not match its content type");
		}
		if (caption != null && caption.length() > MAX_IMAGE_CAPTION_LENGTH) {
			throw new IllegalArgumentException("Image upload caption is too long");
		}
		if (byteLength < 1 || byteLength > MAX_IMAGE_UPLOAD_BYTES) {
			throw new IllegalArgumentException("Image upload size is outside the allowed range");
		}
	}

	public static void validateImageSignature(String contentType, byte[] imageBytes) {
		boolean valid = switch (contentType) {
			case "image/png" -> imageBytes.length >= 8
					&& (imageBytes[0] & 0xFF) == 0x89
					&& imageBytes[1] == 'P' && imageBytes[2] == 'N' && imageBytes[3] == 'G'
					&& imageBytes[4] == 0x0D && imageBytes[5] == 0x0A
					&& imageBytes[6] == 0x1A && imageBytes[7] == 0x0A;
			case "image/jpeg" -> imageBytes.length >= 3
					&& (imageBytes[0] & 0xFF) == 0xFF
					&& (imageBytes[1] & 0xFF) == 0xD8
					&& (imageBytes[2] & 0xFF) == 0xFF;
			case "image/gif" -> imageBytes.length >= 6
					&& imageBytes[0] == 'G' && imageBytes[1] == 'I' && imageBytes[2] == 'F'
					&& imageBytes[3] == '8' && (imageBytes[4] == '7' || imageBytes[4] == '9')
					&& imageBytes[5] == 'a';
			case "image/webp" -> imageBytes.length >= 12
					&& imageBytes[0] == 'R' && imageBytes[1] == 'I' && imageBytes[2] == 'F' && imageBytes[3] == 'F'
					&& imageBytes[8] == 'W' && imageBytes[9] == 'E' && imageBytes[10] == 'B' && imageBytes[11] == 'P';
		default -> false;
		};
		if (!valid) {
			throw new IllegalArgumentException("Image data signature does not match its content type");
		}
	}

	public static String optionalString(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || value.isJsonNull()) {
			return null;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a string or null");
		}
		return value.getAsString();
	}

	public static boolean isValidServerId(String serverId) {
		return serverId.length() <= 128 && SERVER_ID_PATTERN.matcher(serverId).matches();
	}

	public static String channelForScope(String scope, String channelName) {
		return scope + "/" + channelName;
	}

	public static boolean isGlobalChannel(String channel) {
		return isGlobalChannel(channel, "baseline", "general");
	}

	public static boolean isGlobalChannel(String channel, String prefix, String globalName) {
		return channelForScope(prefix, globalName).equals(channel);
	}

	public static boolean isOfflineChannel(String channel) {
		String prefix = "local/";
		return channel.startsWith(prefix) && isValidServerId(channel.substring(prefix.length()));
	}

	public static String offlineChannelForServer(String serverId) {
		return "local/" + serverId;
	}

	public static String channelLabel(String channel) {
		if (isOfflineChannel(channel)) {
			return "/";
		}
		String name = channel.substring(channel.lastIndexOf('/') + 1);
		return name.substring(0, 1).toUpperCase(Locale.ROOT);
	}

	public static String channelColorHex(String channel) {
		return channelColorHex(channel, "baseline", "general");
	}

	public static String channelColorHex(String channel, String prefix, String globalName) {
		if (isOfflineChannel(channel)) {
			return OFFLINE_COLOR_HEX;
		}
		if (isGlobalChannel(channel, prefix, globalName)) {
			return GLOBAL_COLOR_HEX;
		}
		if (isGeneralChannel(channel, globalName)) {
			return serverColorHex(channel.substring(0, channel.indexOf('/')));
		}
		return serverColorHex(channel.substring(channel.lastIndexOf('/') + 1));
	}

	public static String channelLabel(String channel, String networkScope, String generalName) {
		if (isOfflineChannel(channel)) {
			return "/";
		}
		String channelName = channel.substring(channel.lastIndexOf('/') + 1);
		String labelSource = isGeneralChannel(channel, generalName)
				&& !isGlobalChannel(channel, networkScope, generalName)
				? channel.substring(0, channel.indexOf('/')) : channelName;
		return labelSource.substring(0, 1).toUpperCase(Locale.ROOT);
	}

	private static boolean isGeneralChannel(String channel, String generalName) {
		int separator = channel.indexOf('/');
		return separator > 0 && separator == channel.lastIndexOf('/')
				&& channel.substring(separator + 1).equals(generalName);
	}

	public static String serverColorHex(String serverId) {
		double hue = Integer.toUnsignedLong(serverId.hashCode()) % 36_000 / 100.0;
		double saturation = 0.72;
		double lightness = 0.68;
		double chroma = (1 - Math.abs(2 * lightness - 1)) * saturation;
		double hueSection = hue / 60.0;
		double secondComponent = chroma * (1 - Math.abs(hueSection % 2 - 1));
		double red;
		double green;
		double blue;
		if (hueSection < 1) {
			red = chroma;
			green = secondComponent;
			blue = 0;
		} else if (hueSection < 2) {
			red = secondComponent;
			green = chroma;
			blue = 0;
		} else if (hueSection < 3) {
			red = 0;
			green = chroma;
			blue = secondComponent;
		} else if (hueSection < 4) {
			red = 0;
			green = secondComponent;
			blue = chroma;
		} else if (hueSection < 5) {
			red = secondComponent;
			green = 0;
			blue = chroma;
		} else {
			red = chroma;
			green = 0;
			blue = secondComponent;
		}
		double lightnessOffset = lightness - chroma / 2;
		int rgb = (toColorChannel(red + lightnessOffset) << 16)
				| (toColorChannel(green + lightnessOffset) << 8)
				| toColorChannel(blue + lightnessOffset);
		return String.format(Locale.ROOT, "#%06X", rgb);
	}

	private static int toColorChannel(double value) {
		return (int) Math.round(value * 255);
	}
}
