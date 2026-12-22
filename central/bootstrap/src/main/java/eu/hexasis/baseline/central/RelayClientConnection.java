package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadCodec;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageRequest;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginRequest;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginResult;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselinePlatform;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.protocol.BaselineWhitelistSnapshot;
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
import java.util.regex.Pattern;

final class RelayClientConnection {
	private static final Pattern ROLE_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	final WebSocket socket;
	volatile String id;
	String name;
	volatile BaselineServerStatus latestStatus;

	private final RelaySocketServer relay;
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Supplier<Integration> discordIntegration;
	private boolean authenticated;
	private String platform = BaselinePlatform.MINECRAFT.id();
	private String whitelistServerId;
	private String whitelistRoleId = "whitelist";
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
				relay.logLogicMessage("Closing WebSocket connection from " + socket.getRemoteSocketAddress()
						+ ": HELLO registration timed out");
				socket.close(RelaySocketServer.REGISTRATION_TIMEOUT_CLOSE_CODE, "HELLO registration timed out");
			}
		}
	}

	void register(Frame frame) throws IOException {
		name = BaselineProtocol.requireString(frame.data(), "server_name");
		platform = BaselinePlatform.fromId(BaselineProtocol.requireString(frame.data(), "platform")).id();
		String profilePictureUrl = optionalString(frame.data(), "profile_picture_url");
		String serverToken = optionalString(frame.data(), "server_token");
		whitelistServerId = optionalString(frame.data(), "whitelist_server_id");
		String configuredWhitelistRoleId = optionalString(frame.data(), "whitelist_role_id");
		if (configuredWhitelistRoleId != null) {
			whitelistRoleId = configuredWhitelistRoleId;
		}
		if (whitelistServerId != null && !"*".equals(whitelistServerId)
				&& !BaselineProtocol.isValidServerId(whitelistServerId)) {
			sendError("Whitelist server scope must be '*' or lowercase kebab case");
			socket.close();
			return;
		}
		if (!ROLE_ID_PATTERN.matcher(whitelistRoleId).matches()) {
			sendError("Whitelist role ID must be lowercase kebab case");
			socket.close();
			return;
		}
		try {
			id = accountService.authenticateServer(serverToken);
			if (id == null) {
				sendError("Server authentication failed");
				socket.close();
				return;
			}
			authenticated = true;
			if (!BaselineProtocol.isValidServerId(id)) {
				sendError("Server ID must be kebab case (lowercase letters, numbers, and single hyphens)");
				socket.close();
				return;
			}
			if (relay.isCentralServerId(id)) {
				id = null;
				sendError("Game server ID must not match the Central Server ID");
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
			if (profilePictureUrl != null) {
				BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
			}
			accountService.registerConnectedServer(id, name, profilePictureUrl, platform);
			accountService.ensureRole(whitelistRoleScope(), whitelistRoleId, whitelistRoleDisplayName(), null);
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
			socket.close();
			return;
		} catch (SQLException e) {
			throw new IOException("Could not save server registration or whitelist role: " + e.getMessage(), e);
		}

		synchronized (relay.clients) {
			if (relay.clients.containsKey(id)) {
				id = null;
				sendError("Server ID is already connected");
				socket.close();
				return;
			}
			send(BaselineProtocol.frame("WELCOME", Map.of(
					"network_scope", chatScopes.networkScope(),
					"server_scope", id,
					"general_channel_name", chatScopes.generalChannelName())));
			relay.clients.put(id, this);
		}
		relay.recordServerRegistration(id, name, System.currentTimeMillis());
		relay.syncInitialState(this);
		if (authenticated) {
			sendWhitelistSnapshot();
		}
		relay.sendDiscordEmojiSnapshot(this);
		relay.logLogicMessage("Server connected: " + name + " (" + id + ")");
		Integration discord = discordIntegration.get();
		if (discord != null) {
			discord.markServerOnline(id, name);
		}
	}

	private String whitelistRoleScope() {
		if ("*".equals(whitelistServerId)) {
			return null;
		}
		return whitelistServerId == null ? id : whitelistServerId;
	}

	private String whitelistRoleDisplayName() {
		StringBuilder displayName = new StringBuilder();
		for (String word : whitelistRoleId.split("-")) {
			if (!displayName.isEmpty()) {
				displayName.append(' ');
			}
			displayName.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return displayName.length() > 100 ? displayName.substring(0, 100) : displayName.toString();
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
			case "PLAYER_LOGIN_CHECK" -> handlePlayerLoginCheck(frame);
			case "MENTION_QUERY" -> handleMentionQuery(frame);
			case "USER_SUBSCRIBE" -> relay.subscribeUser(this, BaselineProtocol.decodeUserSubscription(frame));
			case "USER_UNSUBSCRIBE" -> relay.unsubscribeUser(this, BaselineProtocol.decodeUserSubscription(frame));
			case "MESSAGE" -> handleMessage(frame);
			case "PRIVATE_MESSAGE" -> handlePrivateMessage(frame);
			case "EVENT" -> handleEvent(frame);
			case "STATUS" -> handleStatus(frame);
			default -> sendError("Expected MESSAGE, PRIVATE_MESSAGE, EVENT, STATUS, USER_SUBSCRIBE, "
					+ "USER_UNSUBSCRIBE, PLAYER_LOGIN_CHECK, MENTION_QUERY, WHITELIST_REQUEST, or QUIT");
		}
	}

	private void sendWhitelistSnapshot() throws IOException {
		if (!authenticated) {
			sendError("Whitelist sync requires an authenticated game server");
			return;
		}
		List<BaselinePlayerProfile> allowedPlayers;
		try {
			allowedPlayers = accountService.whitelistedPlayerProfiles(
					platform, id, whitelistServerId, whitelistRoleId);
		} catch (SQLException | IllegalArgumentException e) {
			throw new IOException("Could not load whitelist roles for " + id, e);
		}
		int chunkSize = BaselineProtocol.WHITELIST_SYNC_CHUNK_SIZE;
		int chunkCount = Math.max(1, (allowedPlayers.size() + chunkSize - 1) / chunkSize);
		if (chunkCount > 1_000) {
			throw new IOException("Whitelist for " + id + " exceeds the supported snapshot size");
		}
		String snapshotId = UUID.randomUUID().toString();
		for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
			int fromIndex = chunkIndex * chunkSize;
			int toIndex = Math.min(fromIndex + chunkSize, allowedPlayers.size());
			send(BaselineProtocol.encodeWhitelistSnapshot(new BaselineWhitelistSnapshot(
					id, snapshotId, chunkIndex, chunkCount, allowedPlayers.subList(fromIndex, toIndex), platform)));
		}
		relay.logLogicMessage("Whitelist sync sent to " + name + " (" + allowedPlayers.size() + " players, "
				+ chunkCount + " chunks)");
	}

	private void handlePlayerLoginCheck(Frame frame) throws IOException {
		if (!authenticated || id == null || relay.clients.get(id) != this) {
			sendError("Player login checks require an authenticated game server");
			return;
		}
		try {
			BaselinePlayerLoginRequest request = BaselineProtocol.decodePlayerLoginRequest(frame);
			if (!platform.equals(request.platform())) {
				sendError("Player login platform does not match this connection");
				return;
			}
			BaselinePlayerLoginResult result = accountService.checkPlayerLogin(
					request, id, whitelistServerId, whitelistRoleId);
			send(BaselineProtocol.encodePlayerLoginResult(result));
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		} catch (SQLException e) {
			throw new IOException("Could not verify whitelist access for " + id, e);
		}
	}

	private void handleMentionQuery(Frame frame) throws IOException {
		if (!authenticated || id == null || relay.clients.get(id) != this) {
			sendError("Mention queries require an authenticated Minecraft server");
			return;
		}
		try {
			BaselineMentionQuery query = BaselineProtocol.decodeMentionQuery(frame);
			BaselineMentionSuggestions suggestions = accountService.mentionSuggestions(query);
			send(BaselineProtocol.encodeMentionSuggestions(suggestions));
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		} catch (SQLException e) {
			throw new IOException("Could not load linked-user mention suggestions for " + id, e);
		}
	}

	void refreshWhitelistSnapshot() throws IOException {
		if (authenticated) {
			sendWhitelistSnapshot();
		}
	}

	void sendDiscordEmojiSnapshot(List<BaselineDiscordEmoji> emojis) {
		if (!BaselinePlatform.MINECRAFT.id().equals(platform)) {
			return;
		}
		for (String frame : BaselineProtocol.encodeDiscordEmojiSnapshot(emojis)) {
			send(frame);
		}
	}

	String platform() {
		return platform;
	}

	boolean usesWhitelistRoleInScope(String serverId) {
		return !"*".equals(whitelistServerId)
				&& java.util.Objects.equals(whitelistServerId == null ? id : whitelistServerId, serverId);
	}

	void handleImageUpload(ByteBuffer binaryMessage) {
		if (id == null || !socket.isOpen() || relay.clients.get(id) != this) {
			return;
		}
		try {
			BaselineImageUpload upload = BaselineImageUploadCodec.decode(binaryMessage);
			BaselineImageUploadMetadata metadata = upload.metadata();
			relay.recordTraffic(this, "inbound", "IMAGE_UPLOAD", imageUploadTrafficData(metadata));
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
			discord.publishImage(resolvedUpload, mediaProxyUrl -> {
				if (mediaProxyUrl.isEmpty()) {
					return;
				}
				BaselineChatMessage shareMessage = BaselineServer.imageShareMessage(
						sourceServerId, sourceServerName, resolvedMetadata, mediaProxyUrl.orElseThrow());
				relay.broadcastChat(shareMessage, false);
			});
		} catch (IllegalArgumentException e) {
			sendError(e.getMessage());
		} catch (IOException e) {
			relay.logLogicMessage("Could not process image upload: " + e.getMessage());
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
			if (!platform.equals(status.platform())) {
				sendError("Status platform does not match this connection");
				return;
			}
			relay.recordHeartbeat(id, name, System.currentTimeMillis());
			BaselineServerStatus previousStatus = latestStatus;
			latestStatus = status;
			if (previousStatus == null
					|| previousStatus.players().size() != status.players().size()
					|| previousStatus.maxPlayers() != status.maxPlayers()) {
				relay.logLogicMessage("Server status updated for " + name + ": " + status.players().size()
						+ "/" + status.maxPlayers() + " players online");
			}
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
		discord.updateServerStatus(status.serverId(), status.serverName(),
				status.elapsedUptimeSeconds(System.currentTimeMillis()),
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
			relay.broadcastChat(new BaselineChatMessage(
					id, name, channel, user, message, BaselinePlatform.fromId(platform).displayName(),
					sourceUsername == null ? suppliedUser.displayName() : sourceUsername), true);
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

	private static JsonObject imageUploadTrafficData(BaselineImageUploadMetadata metadata) {
		JsonObject data = new JsonObject();
		data.addProperty("channel", metadata.channel());
		data.addProperty("fileName", metadata.fileName());
		data.addProperty("contentType", metadata.contentType());
		data.addProperty("caption", metadata.caption());
		data.addProperty("byteLength", metadata.byteLength());
		JsonObject user = new JsonObject();
		user.addProperty("id", metadata.user().id().toString());
		user.addProperty("nickname", metadata.user().nickname());
		data.add("user", user);
		return data;
	}

	private BaselineUser resolveUser(BaselineUser suppliedUser) throws IOException {
		try {
			return accountService.resolveChatUser(suppliedUser);
		} catch (SQLException e) {
			throw new IOException("Could not resolve chat user " + suppliedUser.id(), e);
		}
	}


	synchronized void send(String json) {
		if (socket.isOpen()) {
			socket.send(json);
			relay.recordTraffic(this, "outbound", json);
		}
	}

	void sendError(String message) {
		relay.logLogicMessage("Request rejected for " + (id == null ? "unregistered connection" : name + " (" + id
				+ ")") + ": " + message);
		send(BaselineProtocol.frame("ERROR", Map.of("message", message)));
	}
}