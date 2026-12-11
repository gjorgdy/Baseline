package eu.hexasis.baseline.central;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadCodec;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageRequest;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.java_websocket.WebSocket;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

final class RelayClientConnection {
	private static final int MENTION_SNAPSHOT_CHUNK_SIZE = 40;
	private static final int MAX_MENTION_SNAPSHOT_CHUNKS = 1_000;

	final WebSocket socket;
	volatile String id;
	String name;
	volatile BaselineServerStatus latestStatus;

	private final RelaySocketServer relay;
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Supplier<Integration> discordIntegration;
	private boolean authenticated;
	private boolean registrationStarted;
	private boolean registrationExpired;
	private ScheduledFuture<?> registrationDeadline;

	RelayClientConnection(WebSocket socket, RelaySocketServer relay,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordIntegration) {
		this.socket = socket;
		this.relay = relay;
		this.chatScopes = chatScopes;
		this.accountService = accountService;
		this.discordIntegration = discordIntegration;
	}

	synchronized boolean beginRegistration() {
		if (registrationStarted || registrationExpired || !socket.isOpen()) {
			return false;
		}
		registrationStarted = true;
		cancelRegistrationDeadline();
		return true;
	}

	synchronized void setRegistrationDeadline(ScheduledFuture<?> deadline) {
		registrationDeadline = deadline;
		if (registrationStarted || registrationExpired || !socket.isOpen()) {
			deadline.cancel(false);
		}
	}

	synchronized void cancelRegistrationDeadline() {
		if (registrationDeadline != null) {
			registrationDeadline.cancel(false);
			registrationDeadline = null;
		}
	}

	void expireRegistration() {
		synchronized (this) {
			if (!registrationStarted && relay.connections.get(socket) == this) {
				registrationExpired = true;
				System.err.printf("Closing WebSocket connection from %s: HELLO registration timed out%n",
						socket.getRemoteSocketAddress());
				socket.close(RelaySocketServer.REGISTRATION_TIMEOUT_CLOSE_CODE, "HELLO registration timed out");
			}
		}
	}

	void register(Frame frame) throws IOException {
		id = BaselineProtocol.requireString(frame.data(), "server_id");
		name = BaselineProtocol.requireString(frame.data(), "server_name");
		String profilePictureUrl = optionalString(frame.data(), "profile_picture_url");
		String serverToken = optionalString(frame.data(), "server_token");
		if (!BaselineProtocol.isValidServerId(id)) {
			sendError("Server ID must be kebab case (lowercase letters, numbers, and single hyphens)");
			socket.close();
			return;
		}
		if (id.equals(chatScopes.networkScope())) {
			sendError("Server local scope cannot equal the network scope");
			socket.close();
			return;
		}
		if (name.isBlank() || name.length() > 128) {
			sendError("Server name must be 1-128 characters");
			socket.close();
			return;
		}
		try {
			authenticated = accountService.authenticateServer(id, serverToken);
			if (!authenticated) {
				id = null;
				sendError("Server authentication failed");
				socket.close();
				return;
			}
			if (profilePictureUrl != null) {
				BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
			}
			accountService.registerConnectedServer(id, name, profilePictureUrl);
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
			socket.close();
			return;
		} catch (SQLException e) {
			throw new IOException("Could not save server registration: " + e.getMessage(), e);
		}

		synchronized (relay.clients) {
			if (relay.clients.putIfAbsent(id, this) != null) {
				id = null;
				sendError("Server ID is already connected");
				socket.close();
				return;
			}
			send(BaselineProtocol.frame("WELCOME", Map.of(
					"network_scope", chatScopes.networkScope(),
					"server_scope", id,
					"general_channel_name", chatScopes.generalChannelName())));
			Map<UUID, String> nicknames;
			Map<UUID, String> roleColors;
			try {
				nicknames = accountService.minecraftNicknames();
				roleColors = accountService.minecraftRoleColors();
			} catch (SQLException e) {
				throw new IOException("Could not load account display data", e);
			}
			Map<String, String> nicknameDictionary = new java.util.LinkedHashMap<>();
			nicknames.forEach((playerId, nickname) -> nicknameDictionary.put(playerId.toString(), nickname));
			Map<String, String> roleColorDictionary = new java.util.LinkedHashMap<>();
			roleColors.forEach((playerId, color) -> roleColorDictionary.put(playerId.toString(), color));
			send(BaselineProtocol.frame("NICK_SYNC", Map.of(
					"nicknames", nicknameDictionary,
					"role_colors", roleColorDictionary)));
			List<BaselineUser> mentionUsers;
			try {
				mentionUsers = accountService.mentionUsers();
			} catch (SQLException e) {
				throw new IOException("Could not load Baseline mention users", e);
			}
			sendMentionSnapshot(mentionUsers);
		}
		if (authenticated) {
			sendWhitelistSnapshot();
		}
		relay.syncOnlinePlayers(this);
		System.out.printf("Connected: %s (%s)%n", name, id);
		Integration discord = discordIntegration.get();
		if (discord != null) {
			discord.markServerOnline(id, name);
		}
	}

	private String optionalString(JsonObject data, String key) {
		var value = data.get(key);
		if (value == null || value.isJsonNull()) {
			return null;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a string or null");
		}
		return value.getAsString();
	}

	void handleFrame(Frame frame) throws IOException {
		switch (frame.type()) {
			case "QUIT" -> socket.close();
			case "WHITELIST_REQUEST" -> sendWhitelistSnapshot();
			case "NICK_REQUEST" -> handleNicknameRequest(
					BaselineProtocol.requireString(frame.data(), "player_uuid"));
			case "MESSAGE" -> handleMessage(frame);
			case "PRIVATE_MESSAGE" -> handlePrivateMessage(frame);
			case "EVENT" -> handleEvent(frame);
			case "STATUS" -> handleStatus(frame);
			default -> sendError("Expected MESSAGE, PRIVATE_MESSAGE, EVENT, STATUS, NICK_REQUEST, "
					+ "WHITELIST_REQUEST, or QUIT");
		}
	}

	private void sendWhitelistSnapshot() throws IOException {
		if (!authenticated) {
			sendError("Whitelist sync requires an authenticated Minecraft server");
			return;
		}
		List<UUID> allowedPlayers;
		try {
			allowedPlayers = accountService.whitelistedMinecraftPlayers(id);
		} catch (SQLException e) {
			throw new IOException("Could not load whitelist roles for " + id, e);
		}
		int chunkSize = 200;
		int chunkCount = Math.max(1, (allowedPlayers.size() + chunkSize - 1) / chunkSize);
		if (chunkCount > 1_000) {
			throw new IOException("Whitelist for " + id + " exceeds the supported snapshot size");
		}
		String snapshotId = UUID.randomUUID().toString();
		for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
			int fromIndex = chunkIndex * chunkSize;
			int toIndex = Math.min(fromIndex + chunkSize, allowedPlayers.size());
			List<String> playerUuids = allowedPlayers.subList(fromIndex, toIndex).stream()
					.map(UUID::toString).toList();
			JsonArray playerArray = new JsonArray();
			playerUuids.forEach(playerArray::add);
			JsonObject data = new JsonObject();
			data.addProperty("server_id", id);
			data.addProperty("snapshot_id", snapshotId);
			data.addProperty("chunk_index", chunkIndex);
			data.addProperty("chunk_count", chunkCount);
			data.add("player_uuids", playerArray);
			send(BaselineProtocol.frame("WHITELIST_SYNC", data));
		}
	}

	void sendMentionSnapshot(List<BaselineUser> users) throws IOException {
		int chunkCount = Math.max(1, (users.size() + MENTION_SNAPSHOT_CHUNK_SIZE - 1)
				/ MENTION_SNAPSHOT_CHUNK_SIZE);
		if (chunkCount > MAX_MENTION_SNAPSHOT_CHUNKS) {
			throw new IOException("Baseline mention directory exceeds the supported snapshot size");
		}
		String snapshotId = UUID.randomUUID().toString();
		for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
			int fromIndex = chunkIndex * MENTION_SNAPSHOT_CHUNK_SIZE;
			int toIndex = Math.min(fromIndex + MENTION_SNAPSHOT_CHUNK_SIZE, users.size());
			JsonArray userArray = new JsonArray();
			users.subList(fromIndex, toIndex).forEach(user -> userArray.add(BaselineProtocol.encodeUser(user)));
			JsonObject data = new JsonObject();
			data.addProperty("snapshot_id", snapshotId);
			data.addProperty("chunk_index", chunkIndex);
			data.addProperty("chunk_count", chunkCount);
			data.add("users", userArray);
			send(BaselineProtocol.frame("MENTION_SYNC", data));
		}
	}

	void refreshWhitelistSnapshot() throws IOException {
		if (authenticated) {
			sendWhitelistSnapshot();
		}
	}

	void handleImageUpload(ByteBuffer binaryMessage) {
		if (id == null || !socket.isOpen() || relay.clients.get(id) != this) {
			return;
		}
		try {
			BaselineImageUpload upload = BaselineImageUploadCodec.decode(binaryMessage);
			BaselineImageUploadMetadata metadata = upload.metadata();
			if (!BaselineServer.isAllowedImageUploadChannel(metadata.channel(), chatScopes, id)) {
				sendError("Channel is not available to this server");
				return;
			}
			BaselineUser suppliedUser = metadata.user();
			if (suppliedUser.nickname() != null
					&& (suppliedUser.nickname().isBlank() || suppliedUser.nickname().length() > 128)) {
				sendError("User nickname must be 1-128 non-blank characters when present");
				return;
			}
			UUID playerUuid = suppliedUser.minecraftUuid();
			BaselineUser resolvedUser = resolveUser(suppliedUser);
			if (playerUuid == null || !playerUuid.equals(resolvedUser.minecraftUuid())) {
				sendError("Resolved image user does not match the Minecraft player");
				return;
			}
			BaselineImageUploadMetadata resolvedMetadata = new BaselineImageUploadMetadata(
					metadata.channel(), resolvedUser, metadata.fileName(), metadata.contentType(),
					metadata.caption(), metadata.byteLength());
			BaselineImageUpload resolvedUpload = new BaselineImageUpload(resolvedMetadata, upload.imageBytes());
			Integration discord = discordIntegration.get();
			if (discord == null) {
				sendError("Discord integration is disabled");
				return;
			}
			String sourceServerId = id;
			String sourceServerName = name;
			discord.publishImage(resolvedUpload, published -> {
				if (!published) {
					return;
				}
				BaselineChatMessage shareMessage = BaselineServer.imageShareMessage(
						sourceServerId, sourceServerName, resolvedMetadata);
				relay.broadcastChat(shareMessage, false);
				System.out.printf("[%s] %s shared an image%n", metadata.channel(), resolvedUser.displayName());
			});
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		} catch (IOException e) {
			System.err.println("Could not process Baseline image upload: " + e.getMessage());
			sendError("Could not process image upload");
		}
	}

	private void handleStatus(Frame frame) throws IOException {
		try {
			BaselineServerStatus status = BaselineProtocol.decodeServerStatus(frame);
			if (!id.equals(status.serverId())) {
				sendError("Status server ID does not match this connection");
				return;
			}
			BaselineServerStatus previousStatus = latestStatus;
			latestStatus = status;
			relay.updateOnlinePlayers(this, previousStatus, status);
			publishStatus(status);
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		}
	}

	private void handlePrivateMessage(Frame frame) {
		try {
			BaselinePrivateMessageRequest request = BaselineProtocol.decodePrivateMessageRequest(frame);
			relay.routePrivateMessage(this, request);
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		}
	}

	void publishLastStatus() throws IOException {
		BaselineServerStatus status = latestStatus;
		if (status != null) {
			publishStatus(status);
		}
	}

	private void publishStatus(BaselineServerStatus status) throws IOException {
		Integration discord = discordIntegration.get();
		if (discord == null) {
			return;
		}
		discord.updateServerStatus(status.serverId(), status.serverName(), status.uptimeSeconds(),
				status.players().size(), status.maxPlayers());
	}

	private void handleEvent(Frame frame) {
		try {
			BaselineEvent event = BaselineProtocol.decodeEvent(frame);
			if (!id.equals(event.sourceServerId())) {
				sendError("Event source server ID does not match this connection");
				return;
			}
			if (!chatScopes.canPublish(id, event.channel())) {
				sendError("Channel is not available to this server");
				return;
			}
			BaselineEvent broadcastEvent = new BaselineEvent(
					id, name, event.channel(), event.color(), event.title(),
					event.icon(), event.image(), event.content(), event.author(), event.authorColor());
			Integration discord = discordIntegration.get();
			if (discord != null) {
				if (event.title().equals("server_started")) {
					discord.markServerOnline(id, name);
				} else if (event.title().equals("server_closed")) {
					discord.markServerOffline(id, name);
				}
			}
			System.out.printf("[%s] %s%s%n", event.channel(), event.title(),
					event.content() == null || event.content().isBlank()
							? "" : ": " + BaselineServer.consoleText(event.content()));
			relay.broadcastFrame(BaselineProtocol.encodeEvent(broadcastEvent));
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		}
	}

	private void handleMessage(Frame frame) throws IOException {
		try {
			String channel = BaselineProtocol.requireString(frame.data(), "channel");
			BaselineUser suppliedUser = BaselineProtocol.decodeUser(requireObject(frame.data(), "user"));
			String message = BaselineProtocol.requireString(frame.data(), "message");
			String sourceUsername = BaselineProtocol.optionalString(frame.data(), "source_username");
			if (!chatScopes.canPublish(id, channel)) {
				sendError("Channel is not available to this server");
				return;
			}
			if (suppliedUser.nickname() != null
					&& (suppliedUser.nickname().isBlank() || suppliedUser.nickname().length() > 128)) {
				sendError("User nickname must be 1-128 non-blank characters when present");
				return;
			}
			if (message.isBlank() || message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
				sendError("Message must be 1-2000 characters");
				return;
			}
			if (sourceUsername != null && (sourceUsername.isBlank() || sourceUsername.length() > 128)) {
				sendError("Original username must be 1-128 non-blank characters when present");
				return;
			}
			BaselineUser user = resolveUser(suppliedUser);
			System.out.printf("[%s] %s: %s%n", channel, user.displayName(), BaselineServer.consoleText(message));
			relay.broadcastFrame(BaselineProtocol.encodeChat(new BaselineChatMessage(
					id, name, channel, user, message, "Minecraft",
					sourceUsername == null ? suppliedUser.displayName() : sourceUsername)));
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		}
	}

	private JsonObject requireObject(JsonObject data, String key) {
		var value = data.get(key);
		if (value == null || !value.isJsonObject()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be an object");
		}
		return value.getAsJsonObject();
	}

	private BaselineUser resolveUser(BaselineUser suppliedUser) throws IOException {
		try {
			return accountService.resolveChatUser(suppliedUser);
		} catch (SQLException e) {
			throw new IOException("Could not resolve chat user " + suppliedUser.id(), e);
		}
	}

	private void handleNicknameRequest(String playerUuid) throws IOException {
		try {
			UUID uuid = UUID.fromString(playerUuid);
			if (!uuid.toString().equalsIgnoreCase(playerUuid)) {
				sendError("Player UUID must be canonical");
				return;
			}
			String nickname = resolveNickname(uuid, "");
			String roleColor = resolveRoleColor(uuid);
			send(BaselineProtocol.frame("NICK", Map.of(
					"player_uuid", uuid.toString(),
					"nickname", nickname,
					"role_color", roleColor == null ? "#FFFFFF" : roleColor)));
		} catch (IllegalArgumentException e) {
			sendError("Nickname request must contain a valid player UUID");
		}
	}

	private String resolveNickname(UUID playerId, String fallback) throws IOException {
		try {
			return accountService.nicknameForMinecraft(playerId, fallback);
		} catch (SQLException e) {
			throw new IOException("Could not look up account nickname for " + playerId, e);
		}
	}

	private String resolveRoleColor(UUID playerId) throws IOException {
		try {
			return accountService.roleColorForMinecraft(playerId);
		} catch (SQLException e) {
			throw new IOException("Could not look up account role color for " + playerId, e);
		}
	}

	synchronized void send(String json) {
		if (socket.isOpen()) {
			socket.send(json);
		}
	}

	void sendError(String message) {
		send(BaselineProtocol.frame("ERROR", Map.of("message", message)));
	}
}