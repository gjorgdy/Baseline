package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.stats.BaselineStatistics;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.MemberCachePolicy;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Owns the JDA lifecycle and composes Discord's focused listeners and synchronizer. */
public final class Integration implements AutoCloseable {
	private final Configuration configuration;
	private final AccountStore accounts;
	private final String globalChannel;
	private final Consumer<String> inboundFrames;
	private final Warnings warnings;
	private final EventTaskExecutor eventTasks;
	private volatile JDA jda;
	private AccountSynchronizer synchronizer;
	private volatile AdminCommands adminCommands;
	private ChatListener chatListener;
	private WebhookSender webhookSender;
	private StatusManager statusManager;

	public Integration(Configuration configuration, AccountStore accounts,
			String globalChannel, Consumer<String> inboundFrames) {
		this.configuration = configuration;
		this.accounts = accounts;
		this.globalChannel = globalChannel;
		this.inboundFrames = inboundFrames;
		this.warnings = new Warnings(configuration);
		this.eventTasks = new EventTaskExecutor(warnings);
	}

	public void start() throws InterruptedException {
		configuration.validate();
		jda = JDABuilder.createDefault(configuration.token(),
						GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT, GatewayIntent.GUILD_MEMBERS)
				.setMemberCachePolicy(MemberCachePolicy.ALL)
				.build()
				.awaitReady();
		Guild guild = jda.getGuildById(configuration.guildId());
		if (guild == null) {
			close();
			throw new IllegalStateException("Discord bot is not a member of configured guild "
					+ configuration.guildId());
		}
		warnings.setGuild(guild);
		if (configuration.statusCategoryId() != null) {
			Category category = guild.getCategoryById(configuration.statusCategoryId());
			if (category == null) {
				close();
				throw new IllegalStateException("Discord status category "
						+ configuration.statusCategoryId() + " was not found in the configured guild");
			}
			StatusManager manager = new StatusManager(accounts, warnings, guild, category);
			statusManager = manager;
			accounts.setServerChangeListener(() -> eventTasks.execute(
					"synchronize Discord server status channels", manager::synchronize));
			manager.start();
		}
		Context context = new Context(configuration, accounts, globalChannel, guild, warnings, eventTasks);
		chatListener = new ChatListener(context, inboundFrames);
		NicknameListener nicknameListener = new NicknameListener(context);
		webhookSender = new WebhookSender(context, jda);
		synchronizer = new AccountSynchronizer(context);
		accounts.setDiscordAccountUnlinkListener(synchronizer::removeMappedRolesFromUnlinkedAccount);
		adminCommands = new AdminCommands(context, synchronizer);
		jda.addEventListener(chatListener, nicknameListener, adminCommands, synchronizer);
		adminCommands.register();
		nicknameListener.synchronizeGuildMembers(nicknamesSynchronized -> {
			if (!nicknamesSynchronized) {
				warnings.warn("Discord account synchronization was not started because the initial guild nickname "
						+ "scan was incomplete; restart the integration after resolving the reported errors.");
				return;
			}
			accounts.setAccountChangeListener(synchronizer::synchronize);
			synchronizer.start();
			System.out.printf("Discord integration connected to guild %s (%s)%n", guild.getName(), guild.getId());
			printStatistics();
		});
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

	public void updateServerStatus(String serverId, String serverName, long uptimeSeconds, int onlinePlayers,
			int maxPlayers) {
		if (statusManager != null) {
			statusManager.update(serverId, serverName, uptimeSeconds, onlinePlayers, maxPlayers);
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
		AdminCommands commands = adminCommands;
		if (commands == null) {
			return CompletableFuture.failedFuture(new IllegalStateException("Discord admin commands are not ready"));
		}
		return commands.linkChannelFromAdminPanel(baselineChannel, discordChannelId, displayName);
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
		AdminCommands commands = adminCommands;
		if (commands == null) {
			return CompletableFuture.failedFuture(new IllegalStateException("Discord admin commands are not ready"));
		}
		return commands.linkAccountFromAdminPanel(discordUserId, minecraftId);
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
		AccountSynchronizer activeSynchronizer = synchronizer;
		if (activeSynchronizer != null) {
			activeSynchronizer.synchronizeMappedRole(discordRoleId);
		}
		warnings.checkRole(discordRole);
		return replaced;
	}

	public void markServerOnline(String serverId, String serverName) {
		if (statusManager != null) {
			statusManager.markOnline(serverId, serverName);
		}
		AdminCommands commands = adminCommands;
		if (commands != null) {
			commands.register();
		}
	}

	public void markServerOffline(String serverId, String serverName) {
		if (statusManager != null) {
			statusManager.markOffline(serverId, serverName);
		}
	}

	@Override
	public void close() {
		accounts.setAccountChangeListener(null);
		accounts.setDiscordAccountUnlinkListener(null);
		if (statusManager != null) {
			accounts.setServerChangeListener(null);
			statusManager.close();
		}
		if (synchronizer != null) {
			synchronizer.close();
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
