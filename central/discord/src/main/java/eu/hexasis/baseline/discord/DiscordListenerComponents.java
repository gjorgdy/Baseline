package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Operations exposed by the listener group created for an active Discord integration. */
public interface DiscordListenerComponents extends AutoCloseable {
	/** Returns the event listeners that must be registered with JDA. */
	List<ListenerAdapter> eventListeners();

	/** Registers the Discord admin slash commands. */
	void registerAdminCommands();

	/** Synchronizes the initial guild member snapshot. */
	void synchronizeGuildMembers(Consumer<Boolean> completion);

	/** Starts periodic account synchronization after initial guild synchronization succeeds. */
	void startAccountSynchronization();

	/** Schedules synchronization for one changed Baseline account. */
	void synchronize(UUID accountId);

	/** Removes mapped Discord roles after a Discord identity is unlinked from an account. */
	void removeMappedRolesFromUnlinkedAccount(String discordId);

	/** Synchronizes one mapped Discord role with its Baseline assignments. */
	void synchronizeMappedRole(String discordRoleId);

	/** Creates a Discord webhook and links its text channel to a Baseline channel. */
	CompletableFuture<Boolean> linkDiscordChannel(
			String baselineChannel, String discordChannelId, String displayName) throws SQLException;

	/** Links a non-bot Discord user to a Minecraft UUID and synchronizes the resulting account. */
	CompletableFuture<AccountStore.LinkResult> linkDiscordAccount(String discordUserId, UUID minecraftId);

	@Override
	void close();
}