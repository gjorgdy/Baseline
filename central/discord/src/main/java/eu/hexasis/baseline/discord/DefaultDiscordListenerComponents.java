package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

final class DefaultDiscordListenerComponents implements DiscordListenerComponents {
	private final List<ListenerAdapter> eventListeners;
	private final NicknameListener nicknameListener;
	private final AdminCommands adminCommands;
	private final AccountSynchronizer synchronizer;

	DefaultDiscordListenerComponents(
			Context context, Consumer<String> inboundFrames, GameProfileResolver profileResolver, JDA jda) {
		ChatListener chatListener = new ChatListener(context, inboundFrames);
		nicknameListener = new NicknameListener(context);
		synchronizer = new AccountSynchronizer(context);
		adminCommands = new AdminCommands(context, synchronizer, profileResolver);
		eventListeners = List.of(chatListener, nicknameListener, adminCommands, synchronizer);
	}

	@Override
	public List<ListenerAdapter> eventListeners() {
		return eventListeners;
	}

	@Override
	public void registerAdminCommands() {
		adminCommands.register();
	}

	@Override
	public void synchronizeGuildMembers(Consumer<Boolean> completion) {
		nicknameListener.synchronizeGuildMembers(completion);
	}

	@Override
	public void startAccountSynchronization() {
		synchronizer.start();
	}

	@Override
	public void synchronize(UUID accountId) {
		synchronizer.synchronize(accountId);
	}

	@Override
	public void removeMappedRolesFromUnlinkedAccount(String discordId) {
		synchronizer.removeMappedRolesFromUnlinkedAccount(discordId);
	}

	@Override
	public void synchronizeMappedRole(String discordRoleId) {
		synchronizer.synchronizeMappedRole(discordRoleId);
	}

	@Override
	public CompletableFuture<Boolean> linkDiscordChannel(
			String baselineChannel, String discordChannelId, String displayName) throws SQLException {
		return adminCommands.linkChannelFromAdminPanel(baselineChannel, discordChannelId, displayName);
	}

	@Override
	public CompletableFuture<AccountStore.LinkResult> linkDiscordAccount(String discordUserId, UUID minecraftId) {
		return adminCommands.linkAccountFromAdminPanel(discordUserId, minecraftId);
	}

	@Override
	public void close() {
		synchronizer.close();
	}
}