package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.stats.BaselineStatistics;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.OnlineStatus;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.MemberCachePolicy;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Owns the JDA lifecycle and composes Discord's focused listeners and synchronizer. */
public final class Integration implements AutoCloseable {
	private static final long ONLINE_USER_COUNT_CACHE_NANOS = 5_000_000_000L;
	private final Configuration configuration;
	private final AccountStore accounts;
	private final String globalChannel;
	private final Consumer<String> inboundFrames;
	private final GameProfileResolver profileResolver;
	private final DiscordListenerFactory listenerFactory;
	private final Warnings warnings;
	private final EventTaskExecutor eventTasks;
	private final GatewayHeartbeatListener gatewayHeartbeatListener = new GatewayHeartbeatListener();
	private volatile JDA jda;
	private volatile DiscordListenerComponents listeners;
	private volatile List<BaselineDiscordEmoji> discordEmojis = List.of();
	private Consumer<UUID> accountChangeListener;
	private Consumer<String> discordAccountUnlinkListener;
	private Runnable serverChangeListener;
	private WebhookSender webhookSender;
	private StatusManager statusManager;
	private ChatChannelTopicManager chatChannelTopicManager;
	private BotUptimePresence botUptimePresence;
	private long cachedOnlineUserCount;
	private long onlineUserCountUpdatedAtNanos;
	private boolean onlineUserCountCached;

	public Integration(Configuration configuration, AccountStore accounts,
			String globalChannel, Consumer<String> inboundFrames, GameProfileResolver profileResolver,
			DiscordListenerFactory listenerFactory, Warnings warnings, EventTaskExecutor eventTasks) {
		this.configuration = Objects.requireNonNull(configuration);
		this.accounts = Objects.requireNonNull(accounts);
		this.globalChannel = globalChannel;
		this.inboundFrames = Objects.requireNonNull(inboundFrames);
		this.profileResolver = Objects.requireNonNull(profileResolver);
		this.listenerFactory = Objects.requireNonNull(listenerFactory);
		this.warnings = Objects.requireNonNull(warnings);
		this.eventTasks = Objects.requireNonNull(eventTasks);
	}

	public void start() throws InterruptedException {
		configuration.validate();
		jda = JDABuilder.createDefault(configuration.token(),
						GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT, GatewayIntent.GUILD_MEMBERS,
						GatewayIntent.GUILD_PRESENCES)
				.addEventListeners(gatewayHeartbeatListener)
				.setMemberCachePolicy(MemberCachePolicy.ALL)
				.build()
				.awaitReady();
		botUptimePresence = new BotUptimePresence(jda, warnings);
		botUptimePresence.start();
		Guild guild = jda.getGuildById(configuration.guildId());
		if (guild == null) {
			close();
			throw new IllegalStateException("Discord bot is not a member of configured guild "
					+ configuration.guildId());
		}
		warnings.setGuild(guild);
		discordEmojis = guild.getEmojis().stream()
				.map(emoji -> new BaselineDiscordEmoji(emoji.getName(), emoji.getId(), emoji.isAnimated()))
				.sorted(java.util.Comparator.comparing(BaselineDiscordEmoji::name, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(BaselineDiscordEmoji::id))
				.toList();
		if (configuration.statusCategoryId() != null) {
			Category category = guild.getCategoryById(configuration.statusCategoryId());
			if (category == null) {
				close();
				throw new IllegalStateException("Discord status category "
						+ configuration.statusCategoryId() + " was not found in the configured guild");
			}
			StatusManager manager = new StatusManager(accounts, warnings, guild, category);
			statusManager = manager;
			serverChangeListener = () -> eventTasks.execute(
					"synchronize Discord server status channels", manager::synchronize);
			accounts.addServerChangeListener(serverChangeListener);
			manager.start();
		}
		ChatChannelTopicManager topicManager = new ChatChannelTopicManager(accounts, warnings, guild, globalChannel);
		chatChannelTopicManager = topicManager;
		topicManager.start();
		Context context = createContext(guild);
		listeners = listenerFactory.create(context, inboundFrames, profileResolver, jda);
		webhookSender = new WebhookSender(context, jda);
		discordAccountUnlinkListener = listeners::removeMappedRolesFromUnlinkedAccount;
		accounts.addDiscordAccountUnlinkListener(discordAccountUnlinkListener);
		jda.addEventListener(listeners.eventListeners().toArray());
		listeners.registerAdminCommands();
		listeners.synchronizeGuildMembers(nicknamesSynchronized -> {
			if (!nicknamesSynchronized) {
				warnings.warn("Discord account synchronization was not started because the initial guild nickname "
						+ "scan was incomplete; restart the integration after resolving the reported errors.");
				return;
			}
			accountChangeListener = listeners::synchronize;
			accounts.addAccountChangeListener(accountChangeListener);
			listeners.startAccountSynchronization();
			System.out.printf("Discord integration connected to guild %s (%s)%n", guild.getName(), guild.getId());
			printStatistics();
		});
	}

	DiscordListenerComponents createListenerComponents(Guild guild, JDA activeJda) {
		Context context = createContext(guild);
		return listenerFactory.create(context, inboundFrames, profileResolver, activeJda);
	}

	private Context createContext(Guild guild) {
		return new Context(configuration, accounts, globalChannel, guild, warnings, eventTasks);
	}

	private void printStatistics() {
		try {
			BaselineStatistics statistics = accounts.statistics();
			System.out.printf("Integration statistics%n"
					+ "  Linked accounts: %d%n"
					+ "  Linked channels: %d%n"
					+ "  Linked roles: %d%n"
					+ "  Parent roles: %d%n",
					statistics.linkedAccounts(), statistics.linkedChannels(),
					statistics.linkedRoles(), statistics.parentRoles());
		} catch (SQLException e) {
			warnings.warn("Could not load integration statistics: " + e.getMessage());
		}
	}

	public void publishChat(BaselineChatMessage message) {
		if (webhookSender != null) {
			webhookSender.publishChat(message);
		}
	}

	public void publishImage(BaselineImageUpload upload, Consumer<Optional<String>> completion) {
		if (webhookSender != null) {
			webhookSender.publishImage(upload, completion);
		} else {
			completion.accept(Optional.empty());
		}
	}

	public void publishEvent(BaselineEvent event) {
		if (webhookSender != null) {
			webhookSender.publishEvent(event);
		}
	}

	/**
	 * Returns the bounded, redacted diagnostic history for the local web administration panel.
	 *
	 * @return recent Discord warnings without raw exception messages or credentials
	 */
	public List<DiscordDiagnostic> recentDiagnostics() {
		return warnings.recentDiagnostics();
	}

	/**
	 * Returns recent webhook delivery states and retry history for the local web administration panel.
	 *
	 * @return recent delivery snapshots without message content or webhook credentials
	 */
	public List<WebhookDeliverySnapshot> recentWebhookDeliveries() {
		WebhookSender activeWebhookSender = webhookSender;
		return activeWebhookSender == null ? List.of() : activeWebhookSender.recentDeliveries();
	}

	/** Reports whether the Discord gateway is currently connected. */
	public boolean isConnected() {
		JDA activeJda = jda;
		return activeJda != null && activeJda.getStatus() == JDA.Status.CONNECTED;
	}

	/** Returns the current configured guild emoji list for relay synchronization. */
	public List<BaselineDiscordEmoji> discordEmojis() {
		return discordEmojis;
	}

	/** Returns the time of the most recently acknowledged Discord gateway heartbeat, or null before the first one. */
	public Long lastHeartbeatAtMillis() {
		return gatewayHeartbeatListener.lastHeartbeatAtMillis();
	}

	/** Sends a direct offline alert to every configured Discord administrator. */
	public void notifyAdminsServerOffline(String serverId, String serverName) {
		JDA activeJda = jda;
		if (activeJda == null) {
			return;
		}
		String message = "Server " + serverName + " (" + serverId
				+ ") has not sent a status packet for at least one minute.";
		for (String adminUserId : configuration.adminUserIds()) {
			activeJda.retrieveUserById(adminUserId).queue(user -> user.openPrivateChannel().queue(
				channel -> channel.sendMessage(message).queue(
						ignored -> { }, failure -> warnings.warnDiscordFailure(
								"send an offline alert to administrator " + adminUserId, failure)),
				failure -> warnings.warnDiscordFailure(
						"open a direct message with administrator " + adminUserId, failure)),
				failure -> warnings.warnDiscordFailure(
						"retrieve configured administrator " + adminUserId, failure));
		}
	}

	/** Returns online human guild members plus the connected bot itself. */
	public synchronized long onlineUserCount() {
		Guild guild = connectedGuild();
		if (guild == null) {
			cachedOnlineUserCount = 0;
			onlineUserCountCached = true;
			onlineUserCountUpdatedAtNanos = System.nanoTime();
			return cachedOnlineUserCount;
		}
		long currentTimeNanos = System.nanoTime();
		if (!onlineUserCountCached || currentTimeNanos - onlineUserCountUpdatedAtNanos
				>= ONLINE_USER_COUNT_CACHE_NANOS) {
			cachedOnlineUserCount = 1 + guild.getMembers().stream()
					.filter(member -> !member.getUser().isBot())
					.filter(member -> member.getOnlineStatus() == OnlineStatus.ONLINE)
					.count();
			onlineUserCountUpdatedAtNanos = currentTimeNanos;
			onlineUserCountCached = true;
		}
		return cachedOnlineUserCount;
	}

	/** Returns the configured guild name when the bot is connected, or an empty string otherwise. */
	public String connectedGuildName() {
		Guild guild = connectedGuild();
		return guild == null ? "" : guild.getName();
	}

	private Guild connectedGuild() {
		JDA activeJda = jda;
		return activeJda == null || activeJda.getStatus() != JDA.Status.CONNECTED
				? null : activeJda.getGuildById(configuration.guildId());
	}

	public void updateServerStatus(BaselineServerStatus status) {
		if (statusManager != null) {
			statusManager.update(status.serverId(), status.serverName(),
					status.elapsedUptimeSeconds(System.currentTimeMillis()), status.players().size(), status.maxPlayers());
		}
		if (chatChannelTopicManager != null) {
			chatChannelTopicManager.update(status);
		}
	}

	/**
	 * Creates a dedicated Discord webhook and links its text channel to a Baseline channel.
	 *
	 * @param baselineChannel Baseline channel identifier
	 * @param discordChannelId text-channel ID in the configured guild
	 * @return a future with whether the operation replaced an existing mapping
	 * @throws SQLException if the Baseline channel or server cannot be validated
	 */
	public CompletableFuture<Boolean> linkDiscordChannel(String baselineChannel, String discordChannelId)
			throws SQLException {
		return linkDiscordChannel(baselineChannel, discordChannelId, null);
	}

	/** Creates a dedicated Discord webhook and links its text channel with an optional Baseline display name.
	 *
	 * @param baselineChannel Baseline channel identifier
	 * @param discordChannelId text-channel ID in the configured guild
	 * @param displayName optional Baseline channel display name
	 * @return a future with whether the operation replaced an existing mapping
	 * @throws SQLException if the Baseline channel or server cannot be validated
	 */
	public CompletableFuture<Boolean> linkDiscordChannel(
			String baselineChannel, String discordChannelId, String displayName) throws SQLException {
		DiscordListenerComponents activeListeners = listeners;
		if (activeListeners == null) {
			return CompletableFuture.failedFuture(new IllegalStateException("Discord admin commands are not ready"));
		}
		return activeListeners.linkDiscordChannel(baselineChannel, discordChannelId, displayName);
	}

	/**
	 * Links a non-bot Discord user to a Minecraft UUID and synchronizes the resulting account.
	 *
	 * @param discordUserId Discord user ID
	 * @param minecraftId Minecraft player UUID
	 * @return a future containing the resulting account and any account it replaced
	 * @throws IllegalStateException if Discord admin commands are not ready
	 */
	public CompletableFuture<AccountStore.LinkResult> linkDiscordAccount(String discordUserId,
			java.util.UUID minecraftId) {
		DiscordListenerComponents activeListeners = listeners;
		if (activeListeners == null) {
			return CompletableFuture.failedFuture(new IllegalStateException("Discord admin commands are not ready"));
		}
		return activeListeners.linkDiscordAccount(discordUserId, minecraftId);
	}

	/**
	 * Retrieves a Discord user's current username through the active JDA session.
	 *
	 * @param discordUserId Discord user ID
	 * @return a future containing the username, or empty when Discord is unavailable or the user was not found
	 */
	public CompletableFuture<Optional<String>> resolveDiscordUsername(String discordUserId) {
		JDA activeJda = jda;
		if (activeJda == null) {
			return CompletableFuture.completedFuture(Optional.empty());
		}
		return activeJda.retrieveUserById(discordUserId).submit()
				.thenApply(user -> Optional.of(user.getName()))
				.exceptionally(failure -> Optional.empty());
	}

	/**
	 * Creates or updates a Baseline role and maps it to a Discord role.
	 *
	 * @param serverId Baseline server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param discordRoleId Discord role ID
	 * @return {@code true} if an existing Discord mapping was replaced
	 * @throws SQLException if the role cannot be defined or mapped
	 */
	public boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException {
		Guild guild = jda == null ? null : jda.getGuildById(configuration.guildId());
		Role discordRole = guild == null ? null : guild.getRoleById(discordRoleId);
		if (discordRole == null) {
			throw new IllegalArgumentException("Discord role was not found in the configured guild");
		}
		java.awt.Color discordColor = discordRole.getColor();
		String color = discordColor == null ? null
				: String.format(java.util.Locale.ROOT, "#%06X", discordColor.getRGB() & 0xFFFFFF);
		accounts.ensureRole(serverId, roleId, discordRole.getName(), color);
		boolean replaced = accounts.linkDiscordRole(serverId, roleId, discordRoleId);
		DiscordListenerComponents activeListeners = listeners;
		if (activeListeners != null) {
			activeListeners.synchronizeMappedRole(discordRoleId);
		}
		warnings.checkRole(discordRole);
		return replaced;
	}

	public void markServerOnline(String serverId, String serverName) {
		if (statusManager != null) {
			statusManager.markOnline(serverId, serverName);
		}
		if (chatChannelTopicManager != null) {
			chatChannelTopicManager.markOnline(serverId);
		}
		DiscordListenerComponents activeListeners = listeners;
		if (activeListeners != null) {
			activeListeners.registerAdminCommands();
		}
	}

	public void markServerOffline(String serverId, String serverName) {
		markServerOffline(serverId, serverName, null);
	}

	public void markServerOffline(String serverId, String serverName, Long lastOnlineAtMillis) {
		if (statusManager != null) {
			statusManager.markOffline(serverId, serverName);
		}
		if (chatChannelTopicManager != null) {
			chatChannelTopicManager.markOffline(serverId, lastOnlineAtMillis);
		}
	}

	@Override
	public void close() {
		discordEmojis = List.of();
		if (accountChangeListener != null) {
			accounts.removeAccountChangeListener(accountChangeListener);
		}
		if (discordAccountUnlinkListener != null) {
			accounts.removeDiscordAccountUnlinkListener(discordAccountUnlinkListener);
		}
		if (serverChangeListener != null) {
			accounts.removeServerChangeListener(serverChangeListener);
		}
		if (statusManager != null) {
			statusManager.close();
		}
		if (chatChannelTopicManager != null) {
			chatChannelTopicManager.close();
		}
		if (botUptimePresence != null) {
			botUptimePresence.close();
		}
		if (listeners != null) {
			listeners.close();
		}
		if (webhookSender != null) {
			webhookSender.close();
		}
		if (jda != null) {
			jda.shutdown();
		}
		eventTasks.close();
	}
}
