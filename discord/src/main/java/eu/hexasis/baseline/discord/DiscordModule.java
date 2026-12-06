package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.MemberCachePolicy;

import java.util.function.Consumer;

/** Owns the JDA lifecycle and composes Discord's focused listeners and synchronizer. */
public final class DiscordModule implements AutoCloseable {
	private final DiscordConfiguration configuration;
	private final DiscordAccountStore accounts;
	private final String globalChannel;
	private final Consumer<String> inboundFrames;
	private final DiscordWarnings warnings;
	private JDA jda;
	private DiscordAccountSynchronizer synchronizer;
	private DiscordChatListener chatListener;
	private DiscordWebhookSender webhookSender;
	private DiscordStatusManager statusManager;

	public DiscordModule(DiscordConfiguration configuration, DiscordAccountStore accounts,
			String globalChannel, Consumer<String> inboundFrames) {
		this.configuration = configuration;
		this.accounts = accounts;
		this.globalChannel = globalChannel;
		this.inboundFrames = inboundFrames;
		this.warnings = new DiscordWarnings(configuration);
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
			statusManager = new DiscordStatusManager(accounts, warnings, guild, category);
			statusManager.start();
		}
		DiscordContext context = new DiscordContext(configuration, accounts, globalChannel, guild, warnings);
		chatListener = new DiscordChatListener(context, inboundFrames);
		DiscordNicknameListener nicknameListener = new DiscordNicknameListener(context);
		webhookSender = new DiscordWebhookSender(context, jda);
		DiscordAdminCommands adminCommands = new DiscordAdminCommands(context);
		synchronizer = new DiscordAccountSynchronizer(context);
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
		});
	}

	public void publishChat(BaselineChatMessage message) {
		if (webhookSender != null) {
			webhookSender.publishChat(message);
		}
	}

	public void publishImage(BaselineImageUpload upload, Consumer<Boolean> completion) {
		if (webhookSender != null) {
			webhookSender.publishImage(upload, completion);
		} else {
			completion.accept(false);
		}
	}

	public void publishEvent(BaselineEvent event) {
		if (webhookSender != null) {
			webhookSender.publishEvent(event);
		}
	}

	public void updateServerStatus(String serverId, String serverName, long uptimeSeconds, int onlinePlayers,
			int maxPlayers) {
		if (statusManager != null) {
			statusManager.update(serverId, serverName, uptimeSeconds, onlinePlayers, maxPlayers);
		}
	}

	public void markServerOnline(String serverId, String serverName) {
		if (statusManager != null) {
			statusManager.markOnline(serverId, serverName);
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
		if (synchronizer != null) {
			synchronizer.close();
		}
		if (jda != null) {
			jda.shutdown();
		}
	}
}
