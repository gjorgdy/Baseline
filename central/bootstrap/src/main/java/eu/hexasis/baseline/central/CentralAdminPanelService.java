package eu.hexasis.baseline.central;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import eu.hexasis.baseline.admin.AdminBrandingImage;
import eu.hexasis.baseline.admin.AdminPanelService;
import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.AdminActionAuditEntry;
import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.central.objects.Link;
import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.central.objects.UserRole;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.AccountStore.ChannelMapping;
import eu.hexasis.baseline.discord.AccountStore.LinkResult;
import eu.hexasis.baseline.discord.BaselineChannelReference;
import eu.hexasis.baseline.discord.BaselineRoleReference;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.DiscordEnvironmentSettings;
import eu.hexasis.baseline.discord.DiscordDiagnostic;
import eu.hexasis.baseline.discord.GameProfileResolver;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.discord.WebhookDeliverySnapshot;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineUserSubscription;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Adapts the central account, relay, and Discord services to the web admin module. */
final class CentralAdminPanelService implements AdminPanelService {
	private static final List<String> AUDIT_TARGET_FIELDS = List.of(
			"accountId", "otherAccountId", "serverId", "channel", "scope", "roleId", "platform", "externalId",
			"confirmReplacement", "discordChannelId", "discordRoleId", "childRole", "parentRole", "childRoleReference",
			"parentRoleReference");
	private final AccountService accounts;
	private final CentralServerOperations server;
	private final PlayerStatisticsService playerStatistics;
	private final Supplier<Integration> discordIntegration;
	private final DemoDiscordBot demoDiscordBot;
	private final DiscordEnvironmentSettings discordEnvironmentSettings;
	private final CentralEnvironmentSettings centralEnvironmentSettings;
	private volatile String centralServerName;
	private volatile String webAdminLogo;
	private final Runnable restartCentral;
	private final String centralServerId;
	private final GameProfileResolver profileResolver;
	private final ExternalUsernameCache discordUsernameCache;
	private final ExternalUsernameCache minecraftUsernameCache;
	private final ExternalUsernameCache hytaleUsernameCache;

	CentralAdminPanelService(AccountService accounts, CentralServerOperations server,
			PlayerStatisticsService playerStatistics, Supplier<Integration> discordIntegration,
			DiscordEnvironmentSettings discordEnvironmentSettings, GameProfileResolver profileResolver,
			ExternalUsernameCache discordUsernameCache, ExternalUsernameCache minecraftUsernameCache,
			ExternalUsernameCache hytaleUsernameCache) {
		this(accounts, server, playerStatistics, discordIntegration, discordEnvironmentSettings,
				CentralEnvironmentSettings.empty(), CentralSettings.DEFAULT_SERVER_NAME, CentralSettings.DEFAULT_SERVER_ID,
				AdminBrandingImage.DEFAULT_URL, profileResolver, discordUsernameCache, minecraftUsernameCache,
				hytaleUsernameCache, () -> { });
	}

	CentralAdminPanelService(AccountService accounts, CentralServerOperations server,
			PlayerStatisticsService playerStatistics, Supplier<Integration> discordIntegration,
			DiscordEnvironmentSettings discordEnvironmentSettings,
			CentralEnvironmentSettings centralEnvironmentSettings, String centralServerName, String centralServerId,
			GameProfileResolver profileResolver, ExternalUsernameCache discordUsernameCache,
			ExternalUsernameCache minecraftUsernameCache, ExternalUsernameCache hytaleUsernameCache) {
		this(accounts, server, playerStatistics, discordIntegration, discordEnvironmentSettings, centralEnvironmentSettings,
				centralServerName, centralServerId, AdminBrandingImage.DEFAULT_URL, profileResolver,
				discordUsernameCache, minecraftUsernameCache, hytaleUsernameCache, () -> { });
	}

	CentralAdminPanelService(AccountService accounts, CentralServerOperations server,
			PlayerStatisticsService playerStatistics, Supplier<Integration> discordIntegration,
			DiscordEnvironmentSettings discordEnvironmentSettings,
			CentralEnvironmentSettings centralEnvironmentSettings, String centralServerName, String centralServerId,
			String webAdminLogo, GameProfileResolver profileResolver, ExternalUsernameCache discordUsernameCache,
			ExternalUsernameCache minecraftUsernameCache, ExternalUsernameCache hytaleUsernameCache,
			Runnable restartCentral) {
		this(accounts, server, playerStatistics, discordIntegration, discordEnvironmentSettings,
				centralEnvironmentSettings, centralServerName, centralServerId, webAdminLogo, profileResolver,
				discordUsernameCache, minecraftUsernameCache, hytaleUsernameCache, restartCentral, null);
	}

	CentralAdminPanelService(AccountService accounts, CentralServerOperations server,
			PlayerStatisticsService playerStatistics, Supplier<Integration> discordIntegration,
			DiscordEnvironmentSettings discordEnvironmentSettings,
			CentralEnvironmentSettings centralEnvironmentSettings, String centralServerName, String centralServerId,
			String webAdminLogo, GameProfileResolver profileResolver, ExternalUsernameCache discordUsernameCache,
			ExternalUsernameCache minecraftUsernameCache, ExternalUsernameCache hytaleUsernameCache,
			Runnable restartCentral, DemoDiscordBot demoDiscordBot) {
		this.accounts = Objects.requireNonNull(accounts);
		this.server = Objects.requireNonNull(server);
		this.playerStatistics = Objects.requireNonNull(playerStatistics);
		this.discordIntegration = Objects.requireNonNull(discordIntegration);
		this.discordEnvironmentSettings = Objects.requireNonNull(discordEnvironmentSettings);
		this.centralEnvironmentSettings = Objects.requireNonNull(centralEnvironmentSettings);
		this.demoDiscordBot = demoDiscordBot;
		this.centralServerName = Objects.requireNonNull(centralServerName);
		this.webAdminLogo = AdminBrandingImage.normalizeUrl(webAdminLogo);
		this.restartCentral = Objects.requireNonNull(restartCentral);
		this.centralServerId = Objects.requireNonNull(centralServerId);
		this.profileResolver = Objects.requireNonNull(profileResolver);
		this.discordUsernameCache = Objects.requireNonNull(discordUsernameCache);
		this.minecraftUsernameCache = Objects.requireNonNull(minecraftUsernameCache);
		this.hytaleUsernameCache = Objects.requireNonNull(hytaleUsernameCache);
	}

	@Override
	public JsonObject overview() throws SQLException {
		JsonObject overview = new JsonObject();
		overview.addProperty("centralServerName", centralServerName);
		overview.addProperty("centralServerId", centralServerId);
		Map<String, String> registeredServers = accounts.serverDisplayNames();
		Map<String, String> connectedServers = server.connectedServerNames();
		Map<String, BaselineOnlinePlayer> uniqueOnlinePlayers = new LinkedHashMap<>();
		for (BaselineOnlinePlayer player : server.onlinePlayers()) {
			uniqueOnlinePlayers.putIfAbsent(player.platform() + ":" + player.playerId(), player);
		}
		JsonObject statisticsJson = new JsonObject();
		statisticsJson.addProperty("onlinePlayers", uniqueOnlinePlayers.size());
		JsonObject relayTrafficStatistics = server.relayTrafficStatistics();
		statisticsJson.addProperty("messagesLastHour", trafficCount(relayTrafficStatistics, "messagesLastHour"));
		statisticsJson.addProperty("messagesLastDay", trafficCount(relayTrafficStatistics, "messagesLastDay"));
		statisticsJson.addProperty("packetsLastHour", trafficCount(relayTrafficStatistics, "packetsLastHour"));
		statisticsJson.addProperty("packetsLastDay", trafficCount(relayTrafficStatistics, "packetsLastDay"));
		JsonObject overviewActivity = server.overviewActivity();
		overview.add("recentPlayerActivity", overviewActivity.has("recentPlayerActivity")
				? overviewActivity.getAsJsonArray("recentPlayerActivity") : new JsonArray());
		overview.add("activityTrend", overviewActivity.has("activityTrend")
				? overviewActivity.getAsJsonArray("activityTrend") : new JsonArray());
		Integration integration = discordIntegration.get();
		if (integration != null) {
			long onlineDiscordUsers = integration.onlineUserCount();
			statisticsJson.addProperty("onlineDiscordUsers", onlineDiscordUsers);
			JsonObject discordStatus = new JsonObject();
			discordStatus.addProperty("connected", integration.isConnected());
			discordStatus.addProperty("guildName", integration.connectedGuildName());
			discordStatus.addProperty("onlineUsers", onlineDiscordUsers);
			discordStatus.addProperty("lastHeartbeatAtMillis", integration.lastHeartbeatAtMillis());
			overview.add("discordStatus", discordStatus);
		} else if (demoDiscordBot != null) {
			statisticsJson.addProperty("onlineDiscordUsers", DemoDiscordBot.ONLINE_USER_COUNT);
			overview.add("discordStatus", demoDiscordBot.overviewStatus());
		}
		overview.add("statistics", statisticsJson);
		overview.addProperty("globalChannel", formatChannelReference(server.adminGlobalChannel()));
		List<Account> accountList = accounts.list();
		Map<BaselineUserSubscription, Account> gameAccounts = new HashMap<>();
		for (Account account : accountList) {
			for (Link link : account.links()) {
				if (link.platform().equals("minecraft") || link.platform().equals("hytale")) {
					gameAccounts.put(new BaselineUserSubscription(
							link.platform(), UUID.fromString(link.externalId())), account);
				}
			}
		}
		JsonArray onlinePlayerJson = new JsonArray();
		for (BaselineOnlinePlayer player : uniqueOnlinePlayers.values()) {
			JsonObject playerJson = new JsonObject();
			playerJson.addProperty("name", player.username() == null || player.username().isBlank()
					? player.playerId().toString() : player.username());
			playerJson.addProperty("platform", player.platform());
			Account account = gameAccounts.get(new BaselineUserSubscription(player.platform(), player.playerId()));
			if (account != null) {
				playerJson.addProperty("userId", account.id().toString());
			}
			playerJson.addProperty("serverId", player.serverId());
			playerJson.addProperty("serverName", registeredServers.getOrDefault(player.serverId(), player.serverId()));
			onlinePlayerJson.add(playerJson);
		}
		overview.add("onlinePlayers", onlinePlayerJson);

		JsonArray accountJson = new JsonArray();
		for (Account account : accountList) {
			accountJson.add(accountJson(account));
		}
		overview.add("accounts", accountJson);
		JsonArray roles = new JsonArray();
		accounts.roleDefinitions().stream()
				.map(role -> formatRoleReference(role.serverId(), role.roleId()))
				.sorted()
				.forEach(roles::add);
		overview.add("roles", roles);
		JsonArray roleParents = new JsonArray();
		for (Map.Entry<RoleDefinition, RoleDefinition> relation : accounts.roleParents().entrySet()) {
			JsonObject relationJson = new JsonObject();
			relationJson.addProperty("childRole",
					formatRoleReference(relation.getKey().serverId(), relation.getKey().roleId()));
			relationJson.addProperty("parentRole",
					formatRoleReference(relation.getValue().serverId(), relation.getValue().roleId()));
			roleParents.add(relationJson);
		}
		overview.add("roleParents", roleParents);
		JsonArray roleDetails = new JsonArray();
		for (RoleDetails role : accounts.roleDetails()) {
			JsonObject roleJson = new JsonObject();
			roleJson.addProperty("scope", CentralServerScope.fromStoredScope(role.serverId(), centralServerId));
			roleJson.addProperty("roleId", role.roleId());
			roleJson.addProperty("displayName", role.displayName());
			roleJson.addProperty("color", role.color());
			roleJson.addProperty("priority", role.priority());
			roleDetails.add(roleJson);
		}
		overview.add("roleDetails", roleDetails);

		JsonArray servers = new JsonArray();
		for (Map.Entry<String, String> entry : registeredServers.entrySet().stream()
				.sorted(Map.Entry.comparingByKey()).toList()) {
			JsonObject serverJson = new JsonObject();
			serverJson.addProperty("id", entry.getKey());
			serverJson.addProperty("name", entry.getValue());
			serverJson.addProperty("profilePictureUrl", accounts.serverProfilePictureUrl(entry.getKey()));
			serverJson.addProperty("platform", accounts.serverPlatform(entry.getKey()));
			boolean connected = connectedServers.containsKey(entry.getKey());
			BaselineServerStatus liveStatus = server.connectedServerStatus(entry.getKey());
			serverJson.addProperty("online", connected);
			serverJson.addProperty("health", !connected ? "offline" : liveStatus == null ? "waiting" : "healthy");
			serverJson.addProperty("lastHeartbeatAtMillis", server.lastHeartbeatAtMillis(entry.getKey()));
			serverJson.add("playerCount", liveStatus == null ? JsonNull.INSTANCE
					: new JsonPrimitive(liveStatus.players().size()));
			serverJson.add("maxPlayers", liveStatus == null ? JsonNull.INSTANCE
					: new JsonPrimitive(liveStatus.maxPlayers()));
			serverJson.add("uptimeSeconds", liveStatus == null ? JsonNull.INSTANCE
					: new JsonPrimitive(liveStatus.elapsedUptimeSeconds(System.currentTimeMillis())));
			serverJson.add("liveStatus", liveStatusJsonByPlatform(liveStatus, gameAccounts));
			serverJson.add("whitelistedPlayers", whitelistedPlayersJson(entry.getKey(), gameAccounts));
			servers.add(serverJson);
		}
		overview.add("servers", servers);
		JsonArray channels = new JsonArray();
		for (Channel channel : accounts.channels()) {
			JsonObject channelJson = new JsonObject();
			String externalServerId = CentralServerScope.fromStoredScope(channel.serverId(), centralServerId);
			channelJson.addProperty("serverId", externalServerId);
			channelJson.addProperty("channelId", channel.channelId());
			channelJson.addProperty("displayName", channel.displayName());
			channelJson.addProperty("reference",
					new BaselineChannelReference(externalServerId, channel.channelId()).format());
			channels.add(channelJson);
		}
		overview.add("channels", channels);

		JsonArray channelMappings = new JsonArray();
		accounts.discordChannelMappings().entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.forEach(entry -> {
					ChannelMapping mapping = entry.getValue();
					JsonObject mappingJson = new JsonObject();
					mappingJson.addProperty("baselineChannel", formatChannelReference(entry.getKey()));
					mappingJson.addProperty("discordChannelId", mapping.channelId());
					channelMappings.add(mappingJson);
				});
		overview.add("discordChannels", channelMappings);

		JsonArray roleMappings = new JsonArray();
		accounts.discordRoleMappings().entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.forEach(entry -> {
					JsonObject mappingJson = new JsonObject();
					mappingJson.addProperty("baselineRole", formatRoleReference(entry.getKey()));
					mappingJson.addProperty("discordRoleId", entry.getValue());
					roleMappings.add(mappingJson);
				});
		overview.add("discordRoles", roleMappings);
		return overview;
	}

	private static long trafficCount(JsonObject statistics, String name) {
		return statistics.has(name) ? statistics.get(name).getAsLong() : 0;
	}

	private String formatRoleReference(String serverId, String roleId) {
		return BaselineRoleReference.format(
				CentralServerScope.fromStoredScope(serverId, centralServerId), roleId);
	}

	private String formatRoleReference(String reference) {
		BaselineRoleReference role = BaselineRoleReference.parse(reference, centralServerId);
		return formatRoleReference(role.serverId(), role.roleId());
	}

	private String formatChannelReference(String reference) {
		BaselineChannelReference channel = BaselineChannelReference.parse(
				reference, server.adminGlobalChannel(), centralServerId);
		return new BaselineChannelReference(
				CentralServerScope.fromStoredScope(channel.serverId(), centralServerId), channel.channelId()).format();
	}

	@Override
	public JsonObject settings() throws SQLException {
		CentralSettings settings = centralEnvironmentSettings.applyTo(
				CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings()));
		Configuration discord = discordEnvironmentSettings.applyTo(settings.discordConfiguration());
		JsonObject response = new JsonObject();
		response.addProperty("serverName", settings.serverName());
		response.addProperty("serverId", settings.serverId());
		response.addProperty("discordEnabled", discord.enabled());
		response.addProperty("discordTokenConfigured", discord.token() != null && !discord.token().isBlank());
		response.addProperty("discordGuildId", valueOrEmpty(discord.guildId()));
		response.addProperty("discordAdminUserIds", String.join(", ", discord.adminUserIds().stream().sorted().toList()));
		response.addProperty("discordLogChannelId", valueOrEmpty(discord.logChannelId()));
		response.addProperty("discordStatusCategoryId", valueOrEmpty(discord.statusCategoryId()));
		JsonObject environmentManaged = new JsonObject();
		environmentManaged.addProperty("discordEnabled", discordEnvironmentSettings.isConfigured("DISCORD_ENABLED"));
		environmentManaged.addProperty("discordToken", discordEnvironmentSettings.isConfigured("DISCORD_TOKEN"));
		environmentManaged.addProperty("discordGuildId", discordEnvironmentSettings.isConfigured("DISCORD_GUILD_ID"));
		environmentManaged.addProperty("discordAdminUserIds",
				discordEnvironmentSettings.isConfigured("DISCORD_ADMIN_USER_IDS"));
		environmentManaged.addProperty("discordLogChannelId",
				discordEnvironmentSettings.isConfigured("DISCORD_LOG_CHANNEL_ID"));
		environmentManaged.addProperty("discordStatusCategoryId",
				discordEnvironmentSettings.isConfigured("DISCORD_STATUS_CATEGORY_ID"));
		response.add("discordEnvironmentManaged", environmentManaged);
		response.addProperty("websocketPath", settings.websocketPath());
		response.addProperty("webAdminPort", settings.webAdminPort());
		response.addProperty("websocketPort", settings.websocketPort());
		response.addProperty("webAdminLogo", settings.webAdminLogo());
		JsonObject centralEnvironmentManaged = new JsonObject();
		centralEnvironmentManaged.addProperty("serverName",
				centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.SERVER_NAME));
		centralEnvironmentManaged.addProperty("serverId",
				centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.SERVER_ID));
		centralEnvironmentManaged.addProperty("websocketPath",
				centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.WEBSOCKET_PATH));
		centralEnvironmentManaged.addProperty("webAdminPort",
				centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.WEB_ADMIN_PORT));
		centralEnvironmentManaged.addProperty("websocketPort",
				centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.WEBSOCKET_PORT));
		centralEnvironmentManaged.addProperty("webAdminLogo",
				centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.WEB_ADMIN_LOGO));
		response.add("centralEnvironmentManaged", centralEnvironmentManaged);
		return response;
	}

	@Override
	public boolean isReady() {
		return server.isReady();
	}

	@Override
	public void addRelayTrafficListener(Consumer<JsonObject> listener) {
		server.addRelayTrafficListener(listener);
	}

	@Override
	public void removeRelayTrafficListener(Consumer<JsonObject> listener) {
		server.removeRelayTrafficListener(listener);
	}

	@Override
	public JsonArray auditLog() throws SQLException {
		JsonArray entries = new JsonArray();
		for (AdminActionAuditEntry entry : accounts.recentAdminActions()) {
			JsonObject entryJson = new JsonObject();
			entryJson.addProperty("id", entry.id());
			entryJson.addProperty("occurredAt", entry.occurredAt().toString());
			entryJson.addProperty("action", entry.action());
			entryJson.addProperty("target", entry.target());
			entryJson.addProperty("outcome", entry.outcome());
			entryJson.addProperty("operatorIdentity", entry.operatorIdentity());
			entryJson.addProperty("sourceAddress", entry.sourceAddress());
			entries.add(entryJson);
		}
		return entries;
	}

	@Override
	public JsonArray discordDiagnostics() {
		Integration integration = discordIntegration == null ? null : discordIntegration.get();
		JsonArray diagnostics = new JsonArray();
		if (integration == null) return diagnostics;
		for (DiscordDiagnostic diagnostic : integration.recentDiagnostics()) {
			JsonObject entry = new JsonObject();
			entry.addProperty("occurredAtMillis", diagnostic.occurredAtMillis());
			entry.addProperty("message", diagnostic.message());
			diagnostics.add(entry);
		}
		return diagnostics;
	}

	@Override
	public JsonArray webhookDeliveries() {
		Integration integration = discordIntegration == null ? null : discordIntegration.get();
		JsonArray deliveries = new JsonArray();
		if (integration == null) return deliveries;
		for (WebhookDeliverySnapshot delivery : integration.recentWebhookDeliveries()) {
			JsonObject entry = new JsonObject();
			entry.addProperty("id", delivery.id());
			entry.addProperty("submittedAtMillis", delivery.submittedAtMillis());
			entry.addProperty("operation", delivery.operation());
			entry.addProperty("channel", delivery.channel());
			entry.addProperty("status", delivery.status());
			entry.addProperty("attemptCount", delivery.attemptCount());
			JsonArray attempts = new JsonArray();
			delivery.attemptHistory().forEach(attempts::add);
			entry.add("attemptHistory", attempts);
			entry.addProperty("updatedAtMillis", delivery.updatedAtMillis());
			entry.addProperty("diagnostic", delivery.diagnostic());
			deliveries.add(entry);
		}
		return deliveries;
	}

	@Override
	public JsonObject playerStatistics(String range, String serverId) throws SQLException {
		return playerStatistics(range, serverId, null);
	}

	@Override
	public JsonObject playerStatistics(String range, String serverId, String userId) throws SQLException {
		return playerStatistics(range, serverId, userId, null, null);
	}

	@Override
	public JsonObject playerStatistics(
			String range, String serverId, String userId, String startDate, String endDate) throws SQLException {
		return playerStatistics.statistics(range, serverId, userId, startDate, endDate);
	}

	@Override
	public JsonObject sessionGeography(String range, String serverId) throws SQLException {
		return sessionGeography(range, serverId, null, null);
	}

	@Override
	public JsonObject sessionGeography(String range, String serverId, String startDate, String endDate)
			throws SQLException {
		return playerStatistics.sessionGeography(range, serverId, startDate, endDate);
	}

	@Override
	public String perform(String action, JsonObject fields) throws Exception {
		return perform(action, fields, null);
	}

	@Override
	public String perform(String action, JsonObject fields, String sourceAddress) throws Exception {
		return perform(action, fields, sourceAddress, "unauthenticated");
	}

	@Override
	public String perform(String action, JsonObject fields, String sourceAddress, String operatorIdentity)
			throws Exception {
		String auditAction = action != null && action.matches("[A-Za-z0-9._-]{1,128}") ? action : "invalid";
		String auditTarget = auditTarget(fields);
		String auditOperator = operatorIdentity == null || operatorIdentity.isBlank()
				? "unauthenticated" : operatorIdentity;
		String output;
		try {
			if (action == null || action.isBlank() || fields == null) {
				throw new IllegalArgumentException("An action and its fields are required");
			}
			output = performAction(action, fields);
		} catch (Exception failure) {
			try {
				accounts.recordAdminAction(
						auditAction, auditTarget, "failure", auditOperator, sourceAddress);
			} catch (SQLException auditFailure) {
				failure.addSuppressed(auditFailure);
			}
			throw failure;
		}
		accounts.recordAdminAction(auditAction, auditTarget, "success", auditOperator, sourceAddress);
		return output;
	}

	@Override
	public void afterActionResponse(String action) {
		if ("central.settings.save".equals(action) || "discord.settings.save".equals(action)) {
			restartCentral.run();
		}
	}

	private String performAction(String action, JsonObject fields) throws Exception {
		if (action == null || action.isBlank() || fields == null) {
			throw new IllegalArgumentException("An action and its fields are required");
		}
		return switch (action) {
			case "stats", "account.stats" -> BaselineStatisticsFormatter.summary(accounts.statistics());
			case "central.settings.save", "discord.settings.save" -> saveSettings(action, fields);
			case "chat.say" -> server.executeAdminSay(
					requiredField(fields, "channel"), requiredField(fields, "message"));
			case "event.broadcast" -> server.executeAdminEvent(
					requiredField(fields, "type"), requiredField(fields, "channel"), requiredField(fields, "details"));
			case "account.create" -> createAccount(fields);
			case "account.list" -> listAccounts();
			case "account.show" -> showAccount(requiredField(fields, "accountId"));
			case "account.delete" -> deleteAccount(fields);
			case "account.merge" -> mergeAccounts(fields);
			case "account.linkUsername" -> linkMinecraftUsername(fields);
			case "account.link" -> linkAccount(fields);
			case "account.unlink" -> unlinkAccount(fields);
			case "account.nickname" -> updateNickname(fields);
			case "account.clearNickname" -> clearNickname(fields);
			case "server.register" -> registerServer(fields);
			case "server.update" -> updateServer(fields);
			case "server.delete" -> deleteServer(fields);
			case "server.whitelist.remove" -> removeWhitelistPlayer(fields);
			case "channel.create" -> createChannel(fields);
			case "channel.update" -> updateChannel(fields);
			case "channel.delete" -> deleteChannel(fields);
			case "server.token" -> rotateServerToken(fields);
			case "role.define" -> defineRole(fields);
			case "role.update" -> updateRole(fields);
			case "role.delete" -> deleteRole(fields);
			case "role.grant" -> assignRole(fields, true);
			case "role.revoke" -> assignRole(fields, false);
			case "discord.stats", "discord.channel.list", "discord.channel.link", "discord.channel.unlink",
					"discord.account.link", "discord.account.linkUsername", "discord.account.unlink",
					"discord.role.link", "discord.role.unlink", "discord.role.parent", "discord.role.parentUnlink" ->
				performDiscordAction(action, fields);
			default -> throw new IllegalArgumentException("Unsupported admin action: " + action);
		};
	}

	private String saveSettings(String action, JsonObject fields) throws SQLException {
		CentralSettings current = centralEnvironmentSettings.applyTo(
				CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings()));
		Configuration currentDiscord = current.discordConfiguration();
		boolean saveDiscordSettings = "discord.settings.save".equals(action) || hasDiscordSettingsFields(fields);
		boolean saveCentralSettings = !"discord.settings.save".equals(action);
		boolean enabled = currentDiscord.enabled();
		if (saveDiscordSettings && !discordEnvironmentSettings.isConfigured("DISCORD_ENABLED")
				&& fields.has("discordEnabled")) {
			enabled = parseBooleanField(requiredField(fields, "discordEnabled"), "Discord enabled");
		}
		String token = currentDiscord.token();
		if (saveDiscordSettings && !discordEnvironmentSettings.isConfigured("DISCORD_TOKEN")
				&& fields.has("discordToken")) {
			String submittedToken = optionalField(fields, "discordToken");
			if (submittedToken == null || submittedToken.isBlank()) {
				token = null;
			} else if (!submittedToken.strip().matches("\\*+")) {
				token = submittedToken.strip();
			}
		}
		Set<String> adminUserIds = new LinkedHashSet<>(currentDiscord.adminUserIds());
		if (saveDiscordSettings && !discordEnvironmentSettings.isConfigured("DISCORD_ADMIN_USER_IDS")
				&& fields.has("discordAdminUserIds")) {
			adminUserIds.clear();
			String configuredAdminUserIds = optionalField(fields, "discordAdminUserIds");
			if (configuredAdminUserIds != null) {
				for (String userId : configuredAdminUserIds.split(",")) {
					if (!userId.isBlank()) {
						adminUserIds.add(userId.strip());
					}
				}
			}
		}
		Configuration discord = new Configuration(
				enabled, token,
				!saveDiscordSettings || discordEnvironmentSettings.isConfigured("DISCORD_GUILD_ID")
						|| !fields.has("discordGuildId")
						? currentDiscord.guildId() : emptyToNull(optionalField(fields, "discordGuildId")),
				adminUserIds,
				!saveDiscordSettings || discordEnvironmentSettings.isConfigured("DISCORD_LOG_CHANNEL_ID")
						|| !fields.has("discordLogChannelId")
						? currentDiscord.logChannelId() : emptyToNull(optionalField(fields, "discordLogChannelId")),
				!saveDiscordSettings || discordEnvironmentSettings.isConfigured("DISCORD_STATUS_CATEGORY_ID")
						|| !fields.has("discordStatusCategoryId")
						? currentDiscord.statusCategoryId() : emptyToNull(optionalField(fields, "discordStatusCategoryId")));
		discordEnvironmentSettings.applyTo(discord).validate();
		String serverName = centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.SERVER_NAME)
				|| !saveCentralSettings || !fields.has("serverName")
				? current.serverName() : defaultIfNull(optionalField(fields, "serverName"), current.serverName());
		String serverId = centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.SERVER_ID)
				|| !saveCentralSettings || !fields.has("serverId")
				? current.serverId() : defaultIfNull(optionalField(fields, "serverId"), current.serverId());
		String submittedPath = centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.WEBSOCKET_PATH)
				|| !saveCentralSettings || !fields.has("websocketPath") ? current.websocketPath()
				: optionalField(fields, "websocketPath");
		int webAdminPort = saveCentralSettings ? configuredPort(fields, current.webAdminPort(),
				CentralEnvironmentSettings.WEB_ADMIN_PORT, "webAdminPort", "WEB_ADMIN_PORT") : current.webAdminPort();
		int websocketPort = saveCentralSettings ? configuredPort(fields, current.websocketPort(),
				CentralEnvironmentSettings.WEBSOCKET_PORT, "websocketPort", "WEBSOCKET_PORT") : current.websocketPort();
		String webAdminLogo = centralEnvironmentSettings.isConfigured(CentralEnvironmentSettings.WEB_ADMIN_LOGO)
				|| !saveCentralSettings || !fields.has("webAdminLogo") ? current.webAdminLogo()
				: AdminBrandingImage.normalizeUrl(optionalField(fields, "webAdminLogo"));
		CentralSettings updated = new CentralSettings(
				discord, submittedPath, webAdminPort, websocketPort, webAdminLogo, serverName, serverId);
		ensureCentralServerIdAvailable(updated.serverId());
		accounts.saveApplicationSettings(updated.toStoredValues());
		centralServerName = updated.serverName();
		webAdminLogo = updated.webAdminLogo();
		return "Settings saved. Central Server is restarting to apply changes.";
	}

	private static boolean hasDiscordSettingsFields(JsonObject fields) {
		return fields.has("discordEnabled") || fields.has("discordToken") || fields.has("discordGuildId")
				|| fields.has("discordAdminUserIds") || fields.has("discordLogChannelId")
				|| fields.has("discordStatusCategoryId");
	}

	private int configuredPort(JsonObject fields, int current, String environmentVariable,
			String fieldName, String settingName) {
		if (centralEnvironmentSettings.isConfigured(environmentVariable) || !fields.has(fieldName)) {
			return current;
		}
		return CentralSettings.parsePort(requiredField(fields, fieldName), settingName);
	}

	String serverName() {
		return centralServerName;
	}

	String webAdminLogo() {
		return webAdminLogo;
	}

	private static boolean parseBooleanField(String value, String fieldName) {
		String normalized = value.strip();
		if (normalized.equals("true")) {
			return true;
		}
		if (normalized.equals("false")) {
			return false;
		}
		throw new IllegalArgumentException(fieldName + " must be true or false");
	}

	private static String auditTarget(JsonObject fields) {
		JsonObject target = new JsonObject();
		if (fields == null) {
			return target.toString();
		}
		for (String fieldName : AUDIT_TARGET_FIELDS) {
			JsonElement value = fields.get(fieldName);
			if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) {
				continue;
			}
			String valueText = value.getAsString().strip();
			if (!valueText.isEmpty()) {
				target.addProperty(fieldName, valueText.length() > 128 ? valueText.substring(0, 128) : valueText);
				if (target.toString().length() > 1024) {
					target.remove(fieldName);
				}
			}
		}
		return target.toString();
	}

	private String deleteAccount(JsonObject fields) throws SQLException {
		UUID accountId = parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID");
		accounts.deleteAccount(accountId);
		return "Deleted account " + accountId;
	}

	private String listAccounts() throws SQLException {
		return accounts.list().stream()
				.map(account -> String.format(java.util.Locale.ROOT,
						"%s  created=%s  nickname=%s  links=%d  roles=%d",
						account.id(), Instant.ofEpochMilli(account.createdAt()),
						account.nickname() == null ? "-" : account.nickname(),
						account.links().size(), account.roles().size()))
				.collect(java.util.stream.Collectors.joining(System.lineSeparator()));
	}

	private String showAccount(String accountIdValue) throws SQLException {
		UUID accountId = parseCanonicalUuid(accountIdValue, "Account ID");
		Account account = accounts.find(accountId);
		if (account == null) {
			throw new IllegalArgumentException("Account does not exist: " + accountId);
		}
		List<String> lines = new ArrayList<>(List.of(
				"Account: " + account.id(),
				"Created: " + Instant.ofEpochMilli(account.createdAt()),
				"Nickname: " + (account.nickname() == null ? "-" : account.nickname()),
				"Links:"));
		if (account.links().isEmpty()) {
			lines.add("  (none)");
		} else {
			account.links().forEach(link -> lines.add("  " + link.platform() + " " + link.externalId()));
		}
		lines.add("Roles:");
		if (account.roles().isEmpty()) {
			lines.add("  (none)");
		} else {
			account.roles().forEach(role -> lines.add(String.format(java.util.Locale.ROOT,
					"  %s/%s (%s) color=%s priority=%d",
					role.serverId() == null ? "global" : role.serverId(), role.roleId(), role.displayName(),
					role.color() == null ? "#FFFFFF" : role.color(), role.priority())));
		}
		return String.join(System.lineSeparator(), lines);
	}

	private String mergeAccounts(JsonObject fields) throws SQLException {
		UUID survivor = accounts.merge(
				parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID"),
				parseCanonicalUuid(requiredField(fields, "otherAccountId"), "Account ID"));
		return "Merged accounts. Oldest account retained: " + survivor;
	}

	private String linkAccount(JsonObject fields) throws SQLException {
		UUID accountId = parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID");
		String platform = requiredField(fields, "platform");
		String externalId = requiredField(fields, "externalId");
		requireLinkReplacementConfirmation(accountId, platform, externalId, fields);
		accounts.link(accountId, platform, externalId);
		return "Linked " + platform + " identity to " + accountId;
	}

	private void requireLinkReplacementConfirmation(
			UUID accountId, String platform, String externalId, JsonObject fields) throws SQLException {
		Account account = accounts.find(accountId);
		if (account == null) {
			return;
		}
		Link existingLink = account.links().stream()
				.filter(link -> link.platform().equalsIgnoreCase(platform))
				.findFirst()
				.orElse(null);
		if (existingLink == null || existingLink.externalId().equalsIgnoreCase(externalId)) {
			return;
		}
		var confirmation = fields.get("confirmReplacement");
		if (confirmation != null && !confirmation.isJsonNull() && confirmation.getAsBoolean()) {
			return;
		}
		throw new IllegalArgumentException(
				"The account already has a " + platform + " identity; confirm replacing it in the admin panel.");
	}

	private String unlinkAccount(JsonObject fields) throws SQLException {
		UUID accountId = parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID");
		String platform = requiredField(fields, "platform");
		accounts.unlink(accountId, platform, requiredField(fields, "externalId"));
		return "Unlinked " + platform + " identity from " + accountId;
	}

	private String updateNickname(JsonObject fields) throws SQLException {
		UUID accountId = parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID");
		accounts.setNickname(accountId, requiredField(fields, "nickname"));
		return "Updated nickname for " + accountId;
	}

	private String clearNickname(JsonObject fields) throws SQLException {
		UUID accountId = parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID");
		accounts.clearNickname(accountId);
		return "Cleared nickname for " + accountId;
	}

	private String rotateServerToken(JsonObject fields) throws SQLException {
		String token = accounts.createServerToken(requiredField(fields, "serverId"));
		return "Rotated server token (save this in the game server config): " + token;
	}

	private String assignRole(JsonObject fields, boolean grant) throws SQLException {
		UUID accountId = parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID");
		String scope = requiredField(fields, "scope");
		String serverId = CentralServerScope.toStoredScope(scope, centralServerId);
		String roleId = requiredField(fields, "roleId");
		if (grant) {
			accounts.grantRole(accountId, serverId, roleId);
			return "Granted " + formatRoleReference(serverId, roleId) + " to " + accountId;
		}
		accounts.revokeRole(accountId, serverId, roleId);
		return "Revoked " + formatRoleReference(serverId, roleId) + " from " + accountId;
	}

	private String deleteServer(JsonObject fields) throws SQLException {
		String serverId = requiredField(fields, "serverId");
		if (server.connectedServerNames().containsKey(serverId)) {
			throw new IllegalArgumentException("Disconnect server " + serverId + " before deleting it");
		}
		accounts.deleteServer(serverId);
		return "Deleted server " + serverId
				+ " and its scoped data, player sessions, and relay-volume history";
	}

	private String deleteRole(JsonObject fields) throws SQLException {
		String scope = requiredField(fields, "scope");
		String serverId = CentralServerScope.toStoredScope(scope, centralServerId);
		String roleId = requiredField(fields, "roleId");
		accounts.deleteRole(serverId, roleId);
		return "Deleted role " + formatRoleReference(serverId, roleId);
	}

	private String createAccount(JsonObject fields) throws SQLException {
		String nickname = optionalField(fields, "nickname");
		return "Created account " + accounts.create(nickname);
	}

	private String linkMinecraftUsername(JsonObject fields) throws Exception {
		UUID accountId = parseCanonicalUuid(requiredField(fields, "accountId"), "Account ID");
		String username = requiredField(fields, "minecraftUsername");
		UUID minecraftId = resolveMinecraftUsername(username);
		requireLinkReplacementConfirmation(accountId, "minecraft", minecraftId.toString(), fields);
		accounts.link(accountId, "minecraft", minecraftId.toString());
		return "Linked Minecraft username " + username + " (" + minecraftId + ") to account " + accountId;
	}

	private String registerServer(JsonObject fields) throws SQLException {
		String serverId = requiredField(fields, "serverId");
		String effectiveCentralServerId = centralEnvironmentSettings.applyTo(
				CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings())).serverId();
		if (serverId.equals(effectiveCentralServerId)) {
			throw new IllegalArgumentException("Game server ID must not match the Central Server ID");
		}
		String displayName = requiredField(fields, "displayName");
		String profilePictureUrl = optionalField(fields, "profilePictureUrl");
		String token = accounts.registerServer(serverId, displayName, profilePictureUrl);
		return "Registered server " + serverId + " (" + displayName + ")" + System.lineSeparator()
				+ "Server token (save this in the game server config): " + token;
	}

	private void ensureCentralServerIdAvailable(String serverId) throws SQLException {
		if (accounts.serverDisplayNames().containsKey(serverId)) {
			throw new IllegalArgumentException("Central Server ID must not match a registered game server ID");
		}
	}

	private String updateServer(JsonObject fields) throws SQLException {
		String serverId = requiredField(fields, "serverId");
		String displayName = requiredField(fields, "displayName");
		accounts.updateServerDisplayName(serverId, displayName);
		if (fields.has("profilePictureUrl")) {
			accounts.updateServerProfilePictureUrl(serverId, optionalField(fields, "profilePictureUrl"));
		}
		return "Updated server " + serverId;
	}

	private String removeWhitelistPlayer(JsonObject fields) throws Exception {
		String serverId = requiredField(fields, "serverId");
		String platform = accounts.serverPlatform(serverId);
		if (platform == null) {
			platform = "minecraft";
		}
		UUID playerId = parseCanonicalUuid(requiredField(fields, "playerUuid"), platform + " UUID");
		if (!accounts.whitelistedPlayers(platform, serverId, null, "whitelist").contains(playerId)) {
			throw new IllegalArgumentException("Player is no longer whitelisted on " + serverId);
		}
		Account account = accounts.find(platform, playerId.toString());
		if (account == null || !accounts.revokeWhitelistAccess(account.id(), serverId)) {
			throw new IllegalArgumentException("Could not find whitelist access for player " + playerId);
		}
		return "Removed " + playerId + " from the " + serverId + " whitelist";
	}

	private String createChannel(JsonObject fields) throws SQLException {
		String scope = requiredField(fields, "serverId");
		String serverId = CentralServerScope.toStoredScope(scope, centralServerId);
		String channelId = requiredField(fields, "channelId");
		Channel channel = accounts.createChannel(serverId, channelId, optionalField(fields, "displayName"));
		return "Created channel " + new BaselineChannelReference(
				CentralServerScope.fromStoredScope(channel.serverId(), centralServerId), channel.channelId()).format()
				+ " (" + channel.displayName() + ")";
	}

	private String updateChannel(JsonObject fields) throws SQLException {
		String scope = requiredField(fields, "serverId");
		String serverId = CentralServerScope.toStoredScope(scope, centralServerId);
		String channelId = requiredField(fields, "channelId");
		String displayName = requiredField(fields, "displayName");
		accounts.updateChannelDisplayName(serverId, channelId, displayName);
		return "Updated channel " + new BaselineChannelReference(
				CentralServerScope.fromStoredScope(serverId, centralServerId), channelId).format();
	}

	private String deleteChannel(JsonObject fields) throws SQLException {
		String scope = requiredField(fields, "serverId");
		String serverId = CentralServerScope.toStoredScope(scope, centralServerId);
		String channelId = requiredField(fields, "channelId");
		if (!accounts.deleteChannel(serverId, channelId)) {
			throw new IllegalArgumentException("Channel is not registered: "
					+ new BaselineChannelReference(
							CentralServerScope.fromStoredScope(serverId, centralServerId), channelId).format());
		}
		return "Deleted channel " + new BaselineChannelReference(
				CentralServerScope.fromStoredScope(serverId, centralServerId), channelId).format();
	}

	private String defineRole(JsonObject fields) throws SQLException {
		String scope = requiredField(fields, "scope");
		String serverId = CentralServerScope.toStoredScope(scope, centralServerId);
		String roleId = requiredField(fields, "roleId");
		String displayName = requiredField(fields, "displayName");
		String color = optionalField(fields, "color");
		String priorityValue = optionalField(fields, "priority");
		int priority = 0;
		if (priorityValue != null) {
			try {
				priority = Integer.parseInt(priorityValue);
			} catch (NumberFormatException exception) {
				throw new IllegalArgumentException("Role priority must be a 32-bit integer", exception);
			}
		}
		accounts.registerRole(serverId, roleId, displayName, color, priority);
		return "Registered role " + formatRoleReference(serverId, roleId)
				+ " (" + displayName + ")";
	}

	private String updateRole(JsonObject fields) throws SQLException {
		String scope = requiredField(fields, "scope");
		String serverId = CentralServerScope.toStoredScope(scope, centralServerId);
		String roleId = requiredField(fields, "roleId");
		String displayName = requiredField(fields, "displayName");
		String color = optionalField(fields, "color");
		String priorityValue = requiredField(fields, "priority");
		int priority;
		try {
			priority = Integer.parseInt(priorityValue);
		} catch (NumberFormatException exception) {
			throw new IllegalArgumentException("Role priority must be a 32-bit integer", exception);
		}
		boolean updateParentRole = fields.has("parentRole");
		String parentRoleReference = updateParentRole ? optionalField(fields, "parentRole") : null;
		BaselineRoleReference parentRole = parentRoleReference == null
				? null : BaselineRoleReference.parse(parentRoleReference, centralServerId);
		accounts.updateRoleDefinition(serverId, roleId, displayName, color, priority);
		if (updateParentRole) {
			if (parentRole == null) {
				accounts.removeRoleParent(serverId, roleId);
			} else {
				accounts.setRoleParent(serverId, roleId,
						CentralServerScope.toStoredScope(parentRole.serverId(), centralServerId), parentRole.roleId());
			}
		}
		return "Updated role " + formatRoleReference(serverId, roleId);
	}

	private String performDiscordAction(String action, JsonObject fields) throws Exception {
		return switch (action) {
			case "discord.stats" -> executeDiscordCommand(List.of("discord", "stats"));
			case "discord.channel.list" -> executeDiscordCommand(List.of("discord", "channel", "list"));
			case "discord.channel.link" -> linkDiscordChannel(fields);
			case "discord.channel.unlink" -> executeDiscordCommand(List.of("discord", "channel", "unlink",
					requiredField(fields, "baselineChannel")));
			case "discord.account.link" -> executeDiscordCommand(List.of("discord", "account", "link",
					requiredField(fields, "discordUserId"), requiredField(fields, "minecraftUuid")));
			case "discord.account.linkUsername" -> executeDiscordCommand(List.of("discord", "account", "link-username",
					requiredField(fields, "discordUserId"), requiredField(fields, "minecraftUsername")));
			case "discord.account.unlink" -> executeDiscordCommand(List.of("discord", "account", "unlink",
					requiredField(fields, "discordUserId")));
			case "discord.role.link" -> linkDiscordRole(fields);
			case "discord.role.unlink" -> executeDiscordCommand(List.of("discord", "role", "unlink",
					requiredField(fields, "baselineRole")));
			case "discord.role.parent" -> executeDiscordCommand(List.of("discord", "role", "parent",
					requiredField(fields, "childRole"), requiredField(fields, "parentRole")));
			case "discord.role.parentUnlink" -> executeDiscordCommand(List.of("discord", "role", "parent-unlink",
					requiredField(fields, "childRole")));
			default -> throw new IllegalArgumentException("Unsupported Discord admin action: " + action);
		};
	}

	private String linkDiscordRole(JsonObject fields) throws Exception {
		String baselineRole = requiredField(fields, "baselineRole");
		List<String> arguments = new ArrayList<>(List.of("discord", "role", "link",
				baselineRole, requiredField(fields, "discordRoleId")));
		String displayName = optionalField(fields, "displayName");
		String color = optionalField(fields, "color");
		if (displayName != null || color != null) {
			arguments.add(displayName == null
					? BaselineRoleReference.parse(baselineRole, centralServerId).roleId() : displayName);
		}
		if (color != null) {
			arguments.add(color);
		}
		return executeDiscordCommand(arguments);
	}

	private String linkDiscordChannel(JsonObject fields) throws Exception {
		List<String> arguments = new ArrayList<>(List.of("discord", "channel", "link",
				requiredField(fields, "baselineChannel"), requiredField(fields, "discordChannelId")));
		String displayName = optionalField(fields, "displayName");
		if (displayName != null) {
			arguments.add(displayName);
		}
		return executeDiscordCommand(arguments);
	}

	private static String requiredField(JsonObject fields, String name) {
		if (!fields.has(name) || !fields.get(name).isJsonPrimitive()
				|| !fields.getAsJsonPrimitive(name).isString()) {
			throw new IllegalArgumentException("A " + name + " value is required");
		}
		String value = fields.get(name).getAsString();
		if (value.isBlank()) {
			throw new IllegalArgumentException("A " + name + " value is required");
		}
		return value;
	}

	private static String optionalField(JsonObject fields, String name) {
		if (!fields.has(name) || fields.get(name).isJsonNull()) {
			return null;
		}
		if (!fields.get(name).isJsonPrimitive() || !fields.getAsJsonPrimitive(name).isString()) {
			throw new IllegalArgumentException(name + " must be a string");
		}
		String value = fields.get(name).getAsString();
		return value.isBlank() ? null : value;
	}

	private static String emptyToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private static String defaultIfNull(String value, String fallback) {
		return value == null ? fallback : value;
	}

	private static String valueOrEmpty(String value) {
		return value == null ? "" : value;
	}

	static JsonElement liveStatusJson(
			BaselineServerStatus status, Map<UUID, Account> minecraftAccounts) {
		if (status == null) {
			return JsonNull.INSTANCE;
		}
		Map<BaselineUserSubscription, Account> platformAccounts = new HashMap<>();
		minecraftAccounts.forEach((playerId, account) -> platformAccounts.put(
				new BaselineUserSubscription(status.platform(), playerId), account));
		return liveStatusJsonByPlatform(status, platformAccounts);
	}

	static JsonElement liveStatusJsonByPlatform(
			BaselineServerStatus status, Map<BaselineUserSubscription, Account> gameAccounts) {
		if (status == null) {
			return JsonNull.INSTANCE;
		}
		JsonObject statusJson = new JsonObject();
		statusJson.addProperty("uptimeSeconds", status.elapsedUptimeSeconds(System.currentTimeMillis()));
		Set<UUID> onlineUserIds = new LinkedHashSet<>();
		JsonArray onlineUserDetails = new JsonArray();
		for (BaselineServerStatus.Player player : status.players()) {
			Account account = gameAccounts.get(new BaselineUserSubscription(status.platform(), player.id()));
			if (account != null && onlineUserIds.add(account.id())) {
				String nickname = account.nickname();
				if (nickname == null || nickname.isBlank()) {
					nickname = player.username();
				}
				JsonObject onlineUser = new JsonObject();
				onlineUser.addProperty("nickname", nickname == null || nickname.isBlank() ? "Unknown user" : nickname);
				onlineUserDetails.add(onlineUser);
			}
		}
		JsonArray onlineUsers = new JsonArray();
		onlineUserIds.forEach(userId -> onlineUsers.add(userId.toString()));
		statusJson.add("online_users", onlineUsers);
		statusJson.add("online_user_details", onlineUserDetails);
		return statusJson;
	}

	private JsonArray whitelistedPlayersJson(
			String serverId, Map<BaselineUserSubscription, Account> gameAccounts)
			throws SQLException {
		JsonArray players = new JsonArray();
		String platform = accounts.serverPlatform(serverId);
		if (platform == null) {
			platform = "minecraft";
		}
		for (UUID playerId : accounts.whitelistedPlayers(platform, serverId, null, "whitelist")) {
			JsonObject playerJson = new JsonObject();
			playerJson.addProperty("id", playerId.toString());
			Account account = gameAccounts.get(new BaselineUserSubscription(platform, playerId));
			String username = account == null || account.nickname() == null ? playerId.toString() : account.nickname();
			playerJson.addProperty("username", username);
			players.add(playerJson);
		}
		return players;
	}

	private JsonObject accountJson(Account account) {
		JsonObject accountJson = new JsonObject();
		accountJson.addProperty("id", account.id().toString());
		accountJson.addProperty("createdAt", account.createdAt());
		accountJson.addProperty("nickname", account.nickname());
		JsonArray links = new JsonArray();
		for (Link link : account.links()) {
			JsonObject linkJson = new JsonObject();
			linkJson.addProperty("platform", link.platform());
			linkJson.addProperty("externalId", link.externalId());
			linkJson.addProperty("username", usernameFor(link));
			links.add(linkJson);
		}
		accountJson.add("links", links);
		JsonArray roles = new JsonArray();
		for (UserRole role : account.roles()) {
			JsonObject roleJson = new JsonObject();
			roleJson.addProperty("scope", CentralServerScope.fromStoredScope(role.serverId(), centralServerId));
			roleJson.addProperty("roleId", role.roleId());
			roleJson.addProperty("displayName", role.displayName());
			roleJson.addProperty("color", role.color());
			roleJson.addProperty("priority", role.priority());
			roles.add(roleJson);
		}
		accountJson.add("roles", roles);
		return accountJson;
	}

	private String usernameFor(Link link) {
		return switch (link.platform()) {
			case "discord" -> discordUsernameCache.cachedOrResolve(link.externalId());
			case "minecraft" -> minecraftUsernameCache.cachedOrResolve(link.externalId());
			case "hytale" -> hytaleUsernameCache.cachedOrResolve(link.externalId());
			default -> null;
		};
	}

	private String executeDiscordCommand(List<String> arguments) throws Exception {
		if (arguments.size() < 2) {
			throw new IllegalArgumentException("Usage: discord <stats|channel|account|role> ...");
		}
		return switch (arguments.get(1).toLowerCase(java.util.Locale.ROOT)) {
			case "stats" -> {
				if (arguments.size() != 2) {
					throw new IllegalArgumentException("Usage: discord stats");
				}
				yield BaselineStatisticsFormatter.summary(accounts.statistics());
			}
			case "channel" -> executeDiscordChannel(arguments);
			case "account" -> executeDiscordAccount(arguments);
			case "role" -> executeDiscordRole(arguments);
			default -> throw new IllegalArgumentException("Unknown Discord command: " + arguments.get(1));
		};
	}

	private String executeDiscordChannel(List<String> arguments) throws Exception {
		if (arguments.size() < 3) {
			throw new IllegalArgumentException("Usage: discord channel <list|link|unlink> ...");
		}
		return switch (arguments.get(2).toLowerCase(java.util.Locale.ROOT)) {
			case "list" -> listDiscordChannels(arguments);
			case "link" -> linkDiscordChannel(arguments);
			case "unlink" -> unlinkDiscordChannel(arguments);
			default -> throw new IllegalArgumentException("Unknown Discord channel command: " + arguments.get(2));
		};
	}

	private String listDiscordChannels(List<String> arguments) throws SQLException {
		if (arguments.size() != 3) {
			throw new IllegalArgumentException("Usage: discord channel list");
		}
		Map<String, ChannelMapping> mappings = accounts.discordChannelMappings();
		if (mappings.isEmpty()) {
			return "No Discord channel mappings are configured.";
		}
		return mappings.entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.map(entry -> entry.getKey() + " -> " + entry.getValue().channelId())
				.collect(java.util.stream.Collectors.joining(System.lineSeparator()));
	}

	private String linkDiscordChannel(List<String> arguments) throws Exception {
		if (arguments.size() < 5 || arguments.size() > 6) {
			throw new IllegalArgumentException(
					"Usage: discord channel link <channel> <discord-channel-id> [display-name]");
		}
		Integration integration = requireDiscordIntegration();
		String displayName = arguments.size() == 6 ? arguments.get(5) : null;
		boolean replaced = awaitDiscord(integration.linkDiscordChannel(arguments.get(3), arguments.get(4), displayName));
		return (replaced ? "Replaced" : "Linked") + " Discord channel for " + arguments.get(3);
	}

	private String unlinkDiscordChannel(List<String> arguments) throws SQLException {
		if (arguments.size() != 4) {
			throw new IllegalArgumentException("Usage: discord channel unlink <channel>");
		}
		boolean removed = accounts.unlinkDiscordChannel(arguments.get(3));
		return removed ? "Removed Discord channel mapping for " + arguments.get(3)
				: "No Discord channel mapping exists for " + arguments.get(3);
	}

	private String executeDiscordAccount(List<String> arguments) throws Exception {
		if (arguments.size() < 3) {
			throw new IllegalArgumentException("Usage: discord account <link|link-username|unlink> ...");
		}
		return switch (arguments.get(2).toLowerCase(java.util.Locale.ROOT)) {
			case "link" -> linkDiscordAccount(arguments);
			case "link-username" -> linkDiscordAccountByUsername(arguments);
			case "unlink" -> unlinkDiscordAccount(arguments);
			default -> throw new IllegalArgumentException("Unknown Discord account command: " + arguments.get(2));
		};
	}

	private String linkDiscordAccount(List<String> arguments) throws Exception {
		if (arguments.size() != 5) {
			throw new IllegalArgumentException("Usage: discord account link <discord-id> <minecraft-uuid>");
		}
		UUID minecraftId = parseCanonicalUuid(arguments.get(4), "Minecraft UUID");
		Integration integration = discordIntegration.get();
		LinkResult result = integration == null
				? accounts.linkDiscordToMinecraftWithResult(arguments.get(3), minecraftId)
				: awaitDiscordAccount(integration.linkDiscordAccount(arguments.get(3), minecraftId));
		return "Linked Discord " + arguments.get(3) + " to Minecraft " + minecraftId
				+ " (account " + result.accountId() + ")";
	}

	private String linkDiscordAccountByUsername(List<String> arguments) throws Exception {
		if (arguments.size() != 5) {
			throw new IllegalArgumentException("Usage: discord account link-username <discord-id> <username>");
		}
		UUID minecraftId = resolveMinecraftUsername(arguments.get(4));
		Integration integration = discordIntegration.get();
		LinkResult result = integration == null
				? accounts.linkDiscordToMinecraftWithResult(arguments.get(3), minecraftId)
				: awaitDiscordAccount(integration.linkDiscordAccount(arguments.get(3), minecraftId));
		return "Linked Discord " + arguments.get(3) + " to Minecraft username " + arguments.get(4)
				+ " (" + minecraftId + "; account " + result.accountId() + ")";
	}

	private UUID resolveMinecraftUsername(String username) throws Exception {
		Optional<UUID> profileId;
		try {
			profileId = profileResolver.resolve("minecraft", username).get(8, TimeUnit.SECONDS);
		} catch (ExecutionException exception) {
			throw new IllegalArgumentException("Minecraft profile lookup failed: " + rootCause(exception).getMessage());
		} catch (TimeoutException exception) {
			throw new IllegalArgumentException("Minecraft profile lookup timed out");
		}
		if (profileId.isEmpty()) {
			throw new IllegalArgumentException("Minecraft username was not found: " + username);
		}
		return profileId.get();
	}

	private String unlinkDiscordAccount(List<String> arguments) throws SQLException {
		if (arguments.size() != 4) {
			throw new IllegalArgumentException("Usage: discord account unlink <discord-id>");
		}
		String discordId = arguments.get(3);
		Account account = accounts.find("discord", discordId);
		if (account == null) {
			return "That Discord user is not linked to an account.";
		}
		accounts.unlink(account.id(), "discord", discordId);
		return "Unlinked Discord " + discordId + "; other links and roles were preserved.";
	}

	private String executeDiscordRole(List<String> arguments) throws Exception {
		if (arguments.size() < 3) {
			throw new IllegalArgumentException("Usage: discord role <link|unlink|parent|parent-unlink> ...");
		}
		return switch (arguments.get(2).toLowerCase(java.util.Locale.ROOT)) {
			case "link" -> linkDiscordRole(arguments);
			case "unlink" -> unlinkDiscordRole(arguments);
			case "parent" -> linkParentRole(arguments);
			case "parent-unlink" -> unlinkParentRole(arguments);
			default -> throw new IllegalArgumentException("Unknown Discord role command: " + arguments.get(2));
		};
	}

	private String linkDiscordRole(List<String> arguments) throws Exception {
		if (arguments.size() < 5 || arguments.size() > 7) {
			throw new IllegalArgumentException(
					"Usage: discord role link <scope/role> <discord-role-id> [<display-name> [#RRGGBB]]");
		}
		BaselineRoleReference role = BaselineRoleReference.parse(arguments.get(3), centralServerId);
		Integration integration = discordIntegration.get();
		boolean replaced;
		if (integration != null) {
			replaced = integration.linkDiscordRole(role.serverId(), role.roleId(), arguments.get(4));
		} else {
			String displayName = arguments.size() >= 6 ? arguments.get(5) : role.roleId();
			String color = arguments.size() == 7 ? arguments.get(6) : null;
			accounts.ensureRole(role.serverId(), role.roleId(), displayName, color);
			replaced = accounts.linkDiscordRole(role.serverId(), role.roleId(), arguments.get(4));
		}
		return (replaced ? "Updated" : "Linked") + " Discord role for " + arguments.get(3);
	}

	private String unlinkDiscordRole(List<String> arguments) throws SQLException {
		if (arguments.size() != 4) {
			throw new IllegalArgumentException("Usage: discord role unlink <scope/role>");
		}
		BaselineRoleReference role = BaselineRoleReference.parse(arguments.get(3), centralServerId);
		boolean removed = accounts.unlinkDiscordRole(role.serverId(), role.roleId());
		return removed ? "Removed Discord role mapping for " + arguments.get(3)
				: "No Discord role mapping exists for " + arguments.get(3);
	}

	private String linkParentRole(List<String> arguments) throws SQLException {
		if (arguments.size() != 5) {
			throw new IllegalArgumentException("Usage: discord role parent <child-scope/role> <parent-scope/role>");
		}
		BaselineRoleReference child = BaselineRoleReference.parse(arguments.get(3), centralServerId);
		BaselineRoleReference parent = BaselineRoleReference.parse(arguments.get(4), centralServerId);
		accounts.setRoleParent(child.serverId(), child.roleId(), parent.serverId(), parent.roleId());
		return "Set " + arguments.get(3) + " to inherit " + arguments.get(4);
	}

	private String unlinkParentRole(List<String> arguments) throws SQLException {
		if (arguments.size() != 4) {
			throw new IllegalArgumentException("Usage: discord role parent-unlink <scope/role>");
		}
		BaselineRoleReference child = BaselineRoleReference.parse(arguments.get(3), centralServerId);
		return accounts.removeRoleParent(child.serverId(), child.roleId())
				? "Removed parent role for " + arguments.get(3)
				: arguments.get(3) + " has no parent role";
	}

	private Integration requireDiscordIntegration() {
		Integration integration = discordIntegration.get();
		if (integration == null) {
			throw new IllegalStateException("Discord integration must be enabled to create channel webhooks");
		}
		return integration;
	}

	private static boolean awaitDiscord(java.util.concurrent.CompletableFuture<Boolean> operation) throws Exception {
		try {
			return operation.get(30, TimeUnit.SECONDS);
		} catch (ExecutionException exception) {
			Throwable cause = rootCause(exception);
			if (cause instanceof Exception causeException) {
				throw causeException;
			}
			throw new IllegalStateException("Discord operation failed", cause);
		} catch (TimeoutException exception) {
			throw new IllegalStateException("Discord operation timed out", exception);
		}
	}

	private static LinkResult awaitDiscordAccount(
			java.util.concurrent.CompletableFuture<LinkResult> operation) throws Exception {
		try {
			return operation.get(30, TimeUnit.SECONDS);
		} catch (ExecutionException exception) {
			Throwable cause = rootCause(exception);
			if (cause instanceof Exception causeException) {
				throw causeException;
			}
			throw new IllegalStateException("Discord account link failed", cause);
		} catch (TimeoutException exception) {
			throw new IllegalStateException("Discord account lookup timed out", exception);
		}
	}

	private static UUID parseCanonicalUuid(String value, String description) {
		try {
			UUID id = UUID.fromString(value);
			if (!id.toString().equalsIgnoreCase(value)) {
				throw new IllegalArgumentException();
			}
			return id;
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException(description + " must be a canonical UUID", exception);
		}
	}

	private static Throwable rootCause(Throwable failure) {
		Throwable cause = failure;
		while ((cause instanceof CompletionException || cause instanceof ExecutionException)
				&& cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause;
	}

}