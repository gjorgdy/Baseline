package eu.hexasis.baseline.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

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
	public static final int VERSION = 9;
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
	public static final int MAX_MENTION_PREFIX_LENGTH = 128;
	public static final int MAX_MENTION_DISPLAY_NAME_LENGTH = 128;
	public static final int MAX_MENTION_SUGGESTION_COUNT = 20;
	public static final int DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE = 64;
	public static final int MAX_DISCORD_EMOJI_COUNT = 1_000;
	public static final int MAX_DISCORD_EMOJI_CHUNKS =
			(MAX_DISCORD_EMOJI_COUNT + DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE - 1)
					/ DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE;
	private static final Pattern SERVER_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	private BaselineProtocol() {
	}

	public record Frame(String type, JsonObject data) {
	}

	public static String frame(String type, Object data) {
		return BaselineFrameCodec.encode(type, data);
	}

	public static Frame parseFrame(String json) {
		return BaselineFrameCodec.decode(json);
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
		if (!message.mentionColors().isEmpty()) {
			JsonObject mentionColors = new JsonObject();
			message.mentionColors().forEach(mentionColors::addProperty);
			data.add("mention_colors", mentionColors);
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
				optionalString(data, "reply_to_message"),
				decodeMentionColors(data));
	}

	private static Map<String, String> decodeMentionColors(JsonObject data) {
		JsonElement colorsElement = data.get("mention_colors");
		if (colorsElement == null) {
			return Map.of();
		}
		if (!colorsElement.isJsonObject()) {
			throw new IllegalArgumentException("Frame field 'mention_colors' must be an object");
		}
		Map<String, String> colors = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> color : colorsElement.getAsJsonObject().entrySet()) {
			JsonElement value = color.getValue();
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("Mention color values must be strings");
			}
			colors.put(color.getKey(), value.getAsString());
		}
		return colors;
	}

	public static String encodeServerStatus(BaselineServerStatus status) {
		return BaselineServerStatusCodec.encode(status);
	}

	public static BaselineServerStatus decodeServerStatus(Frame frame) {
		return BaselineServerStatusCodec.decode(frame);
	}

	public static String encodePlayerPresence(BaselineOnlinePlayer player, boolean online) {
		validateOnlinePlayer(player);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", player.serverId());
		data.addProperty("player_uuid", player.playerId().toString());
		data.addProperty("username", player.username());
		data.addProperty("platform", player.platform());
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
				requireString(data, "username"),
				requireString(data, "platform"));
		validateOnlinePlayer(player);
		return new BaselinePlayerPresence(player, online.getAsBoolean());
	}

	public static String encodeSyncChunk(BaselineSyncChunk chunk) {
		return BaselineSnapshotCodec.encodeSyncChunk(chunk);
	}

	public static BaselineSyncChunk decodeSyncChunk(Frame frame) {
		return BaselineSnapshotCodec.decodeSyncChunk(frame);
	}

	/** Encodes a complete guild emoji snapshot as bounded relay frames. */
	public static List<String> encodeDiscordEmojiSnapshot(List<BaselineDiscordEmoji> emojis) {
		if (emojis == null || emojis.size() > MAX_DISCORD_EMOJI_COUNT
				|| emojis.stream().anyMatch(java.util.Objects::isNull)) {
			throw new IllegalArgumentException("Discord emoji snapshot exceeds the supported size");
		}
		int chunkCount = Math.max(1,
				(emojis.size() + DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE - 1) / DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE);
		String snapshotId = UUID.randomUUID().toString();
		List<String> frames = new ArrayList<>(chunkCount);
		for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
			int start = chunkIndex * DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE;
			int end = Math.min(start + DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE, emojis.size());
			frames.add(encodeDiscordEmojiSnapshotChunk(new BaselineDiscordEmojiSnapshotChunk(
					snapshotId, chunkIndex, chunkCount, emojis.subList(start, end))));
		}
		return List.copyOf(frames);
	}

	/** Encodes one bounded guild emoji snapshot chunk. */
	public static String encodeDiscordEmojiSnapshotChunk(BaselineDiscordEmojiSnapshotChunk chunk) {
		if (chunk == null) {
			throw new IllegalArgumentException("Discord emoji snapshot chunk must not be null");
		}
		JsonObject data = new JsonObject();
		data.addProperty("snapshot_id", chunk.snapshotId());
		data.addProperty("chunk_index", chunk.chunkIndex());
		data.addProperty("chunk_count", chunk.chunkCount());
		JsonArray emojis = new JsonArray();
		for (BaselineDiscordEmoji emoji : chunk.emojis()) {
			JsonObject encodedEmoji = new JsonObject();
			encodedEmoji.addProperty("name", emoji.name());
			encodedEmoji.addProperty("id", emoji.id());
			encodedEmoji.addProperty("animated", emoji.animated());
			emojis.add(encodedEmoji);
		}
		data.add("emojis", emojis);
		return frame("DISCORD_EMOJI_SNAPSHOT", data);
	}

	/** Decodes and validates one guild emoji snapshot chunk from Central. */
	public static BaselineDiscordEmojiSnapshotChunk decodeDiscordEmojiSnapshotChunk(Frame frame) {
		if (!frame.type().equals("DISCORD_EMOJI_SNAPSHOT")) {
			throw new IllegalArgumentException("Expected a DISCORD_EMOJI_SNAPSHOT frame");
		}
		JsonObject data = frame.data();
		JsonElement emojiData = data.get("emojis");
		if (emojiData == null || !emojiData.isJsonArray()
				|| emojiData.getAsJsonArray().size() > DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE) {
			throw new IllegalArgumentException("Frame field 'emojis' must be a bounded array");
		}
		List<BaselineDiscordEmoji> emojis = new ArrayList<>();
		for (JsonElement element : emojiData.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Discord emoji entries must be objects");
			}
			JsonObject emoji = element.getAsJsonObject();
			JsonElement animated = emoji.get("animated");
			if (animated == null || !animated.isJsonPrimitive() || !animated.getAsJsonPrimitive().isBoolean()) {
				throw new IllegalArgumentException("Discord emoji field 'animated' must be a boolean");
			}
			emojis.add(new BaselineDiscordEmoji(
					requireString(emoji, "name"), requireString(emoji, "id"), animated.getAsBoolean()));
		}
		return new BaselineDiscordEmojiSnapshotChunk(
				requireString(data, "snapshot_id"), requireInt(data, "chunk_index"),
				requireInt(data, "chunk_count"), emojis);
	}

	public static String encodeUserSubscription(String type, UUID playerId, String platform) {
		if (type == null || (!type.equals("USER_SUBSCRIBE") && !type.equals("USER_UNSUBSCRIBE"))) {
			throw new IllegalArgumentException("User subscription frame type is invalid");
		}
		if (playerId == null) {
			throw new IllegalArgumentException("User subscription player ID must not be null");
		}
		BaselinePlatform.fromId(platform);
		return frame(type, Map.of("player_uuid", playerId.toString(), "platform", platform));
	}

	public static String encodeUserSubscription(String type, UUID playerId) {
		return encodeUserSubscription(type, playerId, BaselinePlatform.MINECRAFT.id());
	}

	public static BaselineUserSubscription decodeUserSubscription(Frame frame) {
		if (!frame.type().equals("USER_SUBSCRIBE") && !frame.type().equals("USER_UNSUBSCRIBE")) {
			throw new IllegalArgumentException("Expected a user subscription frame");
		}
		return new BaselineUserSubscription(
				requireString(frame.data(), "platform"), requireCanonicalUuid(frame.data(), "player_uuid"));
	}

	/** Encodes a request for the current profile and whitelist decision for one login attempt. */
	public static String encodePlayerLoginRequest(BaselinePlayerLoginRequest request) {
		validatePlayerLoginRequest(request);
		return frame("PLAYER_LOGIN_CHECK", Map.of(
				"request_id", request.requestId().toString(),
				"player_uuid", request.playerId().toString(),
				"username", request.username(),
				"platform", request.platform()));
	}

	/** Decodes and validates a login-attempt lookup request. */
	public static BaselinePlayerLoginRequest decodePlayerLoginRequest(Frame frame) {
		if (!frame.type().equals("PLAYER_LOGIN_CHECK")) {
			throw new IllegalArgumentException("Expected a PLAYER_LOGIN_CHECK frame");
		}
		BaselinePlayerLoginRequest request = new BaselinePlayerLoginRequest(
				requireCanonicalUuid(frame.data(), "request_id"),
				requireCanonicalUuid(frame.data(), "player_uuid"),
				requireString(frame.data(), "username"),
				requireString(frame.data(), "platform"));
		validatePlayerLoginRequest(request);
		return request;
	}

	/** Encodes the current profile and access result for a login-attempt lookup. */
	public static String encodePlayerLoginResult(BaselinePlayerLoginResult result) {
		validatePlayerLoginResult(result);
		JsonObject data = new JsonObject();
		data.addProperty("request_id", result.requestId().toString());
		data.addProperty("platform", result.platform());
		data.addProperty("username", result.username());
		BaselinePlayerProfileCodec.encodeFields(data, "player_uuid",
				new BaselinePlayerProfile(result.playerId(), result.nickname(), result.colour()));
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
		BaselinePlayerProfile profile = BaselinePlayerProfileCodec.decodeFields(frame.data(), "player_uuid");
		BaselinePlayerLoginResult result = new BaselinePlayerLoginResult(
				requireCanonicalUuid(frame.data(), "request_id"),
				profile.uuid(),
				requireString(frame.data(), "username"),
				profile.nickname(),
				profile.colour(),
				whitelistedElement.getAsBoolean(), decodeRoles(frame.data()),
				requireString(frame.data(), "platform"));
		validatePlayerLoginResult(result);
		return result;
	}

	/** Encodes a bounded query for linked Baseline accounts matching a mention prefix. */
	public static String encodeMentionQuery(BaselineMentionQuery query) {
		return BaselineMentionCodec.encodeQuery(query);
	}

	/** Decodes and validates a correlated linked-user mention query. */
	public static BaselineMentionQuery decodeMentionQuery(Frame frame) {
		return BaselineMentionCodec.decodeQuery(frame);
	}

	/** Encodes a bounded result containing Baseline account IDs, display names, and role colors. */
	public static String encodeMentionSuggestions(BaselineMentionSuggestions suggestions) {
		return BaselineMentionCodec.encodeSuggestions(suggestions);
	}

	/** Decodes and validates a correlated linked-user mention result. */
	public static BaselineMentionSuggestions decodeMentionSuggestions(Frame frame) {
		return BaselineMentionCodec.decodeSuggestions(frame);
	}

	/** Encodes a complete chunk of authorized-player profile data. */
	public static String encodeWhitelistSnapshot(BaselineWhitelistSnapshot snapshot) {
		return BaselineSnapshotCodec.encodeWhitelistSnapshot(snapshot);
	}

	/** Decodes and validates one authorized-player profile snapshot chunk. */
	public static BaselineWhitelistSnapshot decodeWhitelistSnapshot(Frame frame) {
		return BaselineSnapshotCodec.decodeWhitelistSnapshot(frame);
	}

	public static String encodeUserUpdate(BaselineUserUpdate update) {
		validateUserUpdate(update);
		JsonObject data = new JsonObject();
		data.addProperty("player_uuid", update.playerId().toString());
		data.addProperty("username", update.username());
		data.addProperty("platform", update.platform());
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
				decodeRoles(data),
				requireString(data, "platform"));
		validateUserUpdate(update);
		return update;
	}

	static JsonObject encodeOnlinePlayer(BaselineOnlinePlayer player) {
		validateOnlinePlayer(player);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", player.serverId());
		data.addProperty("player_uuid", player.playerId().toString());
		data.addProperty("username", player.username());
		data.addProperty("platform", player.platform());
		return data;
	}

	static BaselineOnlinePlayer decodeOnlinePlayer(JsonObject data) {
		BaselineOnlinePlayer player = new BaselineOnlinePlayer(
				requireString(data, "server_id"),
				requireCanonicalUuid(data, "player_uuid"),
				requireString(data, "username"),
				requireString(data, "platform"));
		validateOnlinePlayer(player);
		return player;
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
		BaselinePlatform.fromId(update.platform());
		validateRoles(update.roles());
	}

	private static void validatePlayerLoginRequest(BaselinePlayerLoginRequest request) {
		if (request == null || request.requestId() == null || request.playerId() == null) {
			throw new IllegalArgumentException("Player login request IDs must not be null");
		}
		BaselinePlatform platform = BaselinePlatform.fromId(request.platform());
		validatePlatformUsername(platform, request.username());
	}

	private static void validatePlayerLoginResult(BaselinePlayerLoginResult result) {
		if (result == null || result.requestId() == null || result.playerId() == null) {
			throw new IllegalArgumentException("Player login result IDs must not be null");
		}
		BaselinePlatform platform = BaselinePlatform.fromId(result.platform());
		validatePlatformUsername(platform, result.username());
		BaselinePlayerProfileCodec.validate(
				new BaselinePlayerProfile(result.playerId(), result.nickname(), result.colour()));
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

	private static void validateMinecraftUsername(String username) {
		if (username == null || username.isBlank() || username.length() > 128
				|| username.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Minecraft username must be 1-128 non-blank characters");
		}
	}

	private static void validatePlatformUsername(BaselinePlatform platform, String username) {
		if (platform == BaselinePlatform.MINECRAFT) {
			validateMinecraftUsername(username);
		} else if (!isValidDisplayName(username)) {
			throw new IllegalArgumentException("Hytale username must be 1-128 display characters");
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

	static UUID requireCanonicalUuid(JsonObject data, String key) {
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

	static void validateOnlinePlayer(BaselineOnlinePlayer player) {
		if (player == null || !isValidServerId(player.serverId()) || player.playerId() == null
				|| !isValidDisplayName(player.username())) {
			throw new IllegalArgumentException("Online player identity is invalid");
		}
		BaselinePlatform.fromId(player.platform());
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

	static long requireLong(JsonObject data, String key) {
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

	static int requireInt(JsonObject data, String key) {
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
