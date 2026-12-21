package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.stats.BaselineStatistics;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Central-service operations required by the Discord adapter.
 * The Discord project depends on this contract, not on central persistence classes.
 */
public interface AccountStore {
	/** Finds an account by its Baseline UUID.
	 *
	 * @param accountId Baseline account UUID
	 * @return the matching account, or {@code null} if none exists
	 * @throws SQLException if the account cannot be read
	 */
	LinkedAccount find(UUID accountId) throws SQLException;

	/** Finds an account by one of its linked platform identities.
	 *
	 * @param platform identity provider, such as {@code discord} or {@code minecraft}
	 * @param externalId provider-specific identity identifier
	 * @return the matching account, or {@code null} if none exists
	 * @throws SQLException if the account cannot be read
	 */
	LinkedAccount find(String platform, String externalId) throws SQLException;

	/** Lists all Baseline accounts.
	 *
	 * @return all accounts
	 * @throws SQLException if the accounts cannot be read
	 */
	List<LinkedAccount> list() throws SQLException;

	/** Ensures a Discord identity has a Baseline account, creating one when it is not linked yet.
	 *
	 * @param discordId Discord user ID
	 * @return the Baseline account UUID linked to the Discord identity
	 * @throws SQLException if the account cannot be created or read
	 */
	UUID ensureDiscordAccount(String discordId) throws SQLException;

	/** Resolves linked identities in a chat user to their Baseline account details.
	 *
	 * @param suppliedUser user identity received with the chat message
	 * @return the linked account user, or the supplied identity when it is not linked
	 * @throws SQLException if account data cannot be read
	 */
	BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException;

	/** Links a Discord identity and Minecraft identity to one Baseline account.
	 *
	 * @param discordId Discord user ID
	 * @param minecraftId Minecraft player UUID
	 * @return the account used for the link and any account replaced by the operation
	 * @throws SQLException if the identities cannot be linked
	 */
	LinkResult linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException;

	/** Links a Discord identity and Hytale identity to one Baseline account.
	 *
	 * @param discordId Discord user ID
	 * @param hytaleId Hytale player UUID
	 * @return the account used for the link and any account replaced by the operation
	 * @throws SQLException if the identities cannot be linked
	 */
	LinkResult linkDiscordToHytale(String discordId, UUID hytaleId) throws SQLException;

	/** Removes a linked platform identity from an account.
	 *
	 * @param accountId Baseline account UUID
	 * @param platform identity provider, such as {@code discord}
	 * @param externalId provider-specific identity identifier
	 * @throws SQLException if the identity cannot be unlinked
	 */
	void unlink(UUID accountId, String platform, String externalId) throws SQLException;

	/**
	 * Deletes the entire Baseline account linked to a Discord identity, including its other identities and roles.
	 *
	 * @param discordId Discord user ID
	 * @return {@code true} if an account was deleted
	 * @throws SQLException if the account cannot be deleted
	 */
	boolean deleteDiscordAccount(String discordId) throws SQLException;

	/** Maps a server-scoped or global Baseline channel to a Discord channel and its outbound webhook.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @param displayName optional Baseline display name to set for the channel
	 * @param discordChannelId Discord text-channel ID
	 * @param webhookId webhook ID for outbound messages
	 * @param webhookToken webhook token for outbound messages
	 * @return {@code true} if an existing mapping was replaced
	 * @throws SQLException if the mapping cannot be stored
	 */
	boolean linkDiscordChannel(
			String serverId, String channelId, String displayName,
			String discordChannelId, String webhookId, String webhookToken)
			throws SQLException;

	/** Maps a defined Baseline role to a Discord role.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param discordRoleId Discord role ID
	 * @return {@code true} if an existing mapping was replaced
	 * @throws SQLException if the mapping cannot be stored
	 */
	boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException;

	/** Removes the Discord mapping for a Baseline role.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if a mapping was removed
	 * @throws SQLException if the mapping cannot be removed
	 */
	boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException;

	/** Removes the Discord mapping for a server-scoped or global Baseline channel.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @return {@code true} if a mapping was removed
	 * @throws SQLException if the mapping cannot be removed
	 */
	boolean unlinkDiscordChannel(String serverId, String channelId) throws SQLException;

	/** Assigns the parent role inherited by a child role.
	 *
	 * @param childServerId child role scope, or {@code null} for a global role
	 * @param childRoleId child role identifier
	 * @param parentServerId parent role scope, or {@code null} for a global role
	 * @param parentRoleId parent role identifier
	 * @return {@code true} if the parent relation changed
	 * @throws SQLException if the relation cannot be stored
	 */
	boolean setRoleParent(String childServerId, String childRoleId, String parentServerId, String parentRoleId)
			throws SQLException;

	/** Removes a child role's parent relation.
	 *
	 * @param childServerId child role scope, or {@code null} for a global role
	 * @param childRoleId child role identifier
	 * @return {@code true} if a parent relation was removed
	 * @throws SQLException if the relation cannot be removed
	 */
	boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException;

	/** Creates a role definition only when it does not already exist.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param displayName role display name
	 * @param color optional hexadecimal role color
	 * @return {@code true} if a role definition was created
	 * @throws SQLException if the role cannot be read or created
	 */
	boolean ensureRole(String serverId, String roleId, String displayName, String color) throws SQLException;

	/** Updates an existing Baseline role's display name and color from Discord.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param displayName current Discord role name
	 * @param color current Discord role color
	 * @return {@code true} if the definition changed
	 * @throws SQLException if the role cannot be read or updated
	 */
	boolean synchronizeRoleDefinition(String serverId, String roleId, String displayName, String color)
			throws SQLException;

	/** Assigns a role to an account unless the assignment already exists.
	 *
	 * @param accountId Baseline account UUID
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if the role was assigned
	 * @throws SQLException if the assignment cannot be read or stored
	 */
	boolean grantRoleIfAbsent(UUID accountId, String serverId, String roleId) throws SQLException;

	/** Revokes a mapped role and its descendants from an account when assigned.
	 *
	 * @param accountId Baseline account UUID
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if the role or any descendant assignment was removed
	 * @throws SQLException if the assignment cannot be removed
	 */
	boolean revokeRoleIfPresent(UUID accountId, String serverId, String roleId) throws SQLException;

	/** Returns Discord channel mappings keyed by Baseline channel identifier.
	 *
	 * @return an immutable map of Baseline channel IDs to Discord channel and webhook details
	 * @throws SQLException if the mappings cannot be read
	 */
	Map<String, ChannelMapping> discordChannelMappings() throws SQLException;

	/** Returns all registered server-scoped and global channels for Discord autocomplete.
	 *
	 * @return canonical channel references, with a null server ID for global channels
	 * @throws SQLException if the channel definitions cannot be read
	 */
	List<BaselineChannelReference> baselineChannels() throws SQLException;

	/** Returns Discord role mappings keyed by Baseline role reference.
	 *
	 * @return an immutable map of Baseline role references to Discord role IDs
	 * @throws SQLException if the mappings cannot be read
	 */
	Map<String, String> discordRoleMappings() throws SQLException;

	/** Returns all defined Baseline roles for Discord command suggestions.
	 *
	 * @return all global and server-scoped role references
	 * @throws SQLException if the role definitions cannot be read
	 */
	List<BaselineRoleReference> baselineRoleReferences() throws SQLException;

	/**
	 * Returns the canonical server ID used to display and parse the global scope for this Central instance.
	 *
	 * @return the configured Central Server ID representing global scope in references
	 */
	default String globalServerId() {
		return "baseline";
	}

	/** Returns current counts of Discord-linked accounts, channel links, role links, and parent-role relationships.
	 *
	 * @return the current Baseline integration statistics
	 * @throws SQLException if the statistics cannot be read
	 */
	BaselineStatistics statistics() throws SQLException;

	/** Checks whether a server has been registered with Baseline.
	 *
	 * @param serverId Baseline server identifier
	 * @return {@code true} if the server is registered
	 * @throws SQLException if the server cannot be checked
	 */
	boolean isRegisteredServer(String serverId) throws SQLException;

	/** Finds the display name for a registered server.
	 *
	 * @param serverId Baseline server identifier
	 * @return the registered display name
	 * @throws SQLException if the name cannot be read
	 */
	String serverDisplayName(String serverId) throws SQLException;

	/** Returns the optional profile picture URL for a registered server.
	 *
	 * @param serverId Baseline server identifier
	 * @return the profile picture URL, or {@code null} when no picture is configured or the server is unregistered
	 * @throws SQLException if the profile picture URL cannot be read
	 */
	String serverProfilePictureUrl(String serverId) throws SQLException;

	/** Returns the display names for all registered servers.
	 *
	 * @return an immutable map of server IDs to display names
	 * @throws SQLException if the names cannot be read
	 */
	Map<String, String> serverDisplayNames() throws SQLException;

	/**
	 * Returns the distinct game platforms bound to registered servers.
	 *
	 * @return sorted platform identifiers for connected registered servers
	 * @throws SQLException if the registered platforms cannot be read
	 */
	List<String> registeredServerPlatforms() throws SQLException;

	/** Registers a callback invoked after a server is registered, renamed, or removed.
	 *
	 * @param listener callback to append to the server-change notifications
	 */
	void addServerChangeListener(Runnable listener);

	/** Removes a callback previously registered for server changes.
	 *
	 * @param listener callback to remove
	 */
	void removeServerChangeListener(Runnable listener);

	/** Returns configured Discord status channels keyed by Baseline server ID.
	 *
	 * @return an immutable map of server IDs to Discord channel IDs
	 * @throws SQLException if the mappings cannot be read
	 */
	Map<String, String> discordStatusChannels() throws SQLException;

	/** Sets the Discord channel used to display a server's status.
	 *
	 * @param serverId registered Baseline server identifier
	 * @param channelId Discord channel ID
	 * @throws SQLException if the mapping cannot be stored
	 */
	void setDiscordStatusChannel(String serverId, String channelId) throws SQLException;

	/** Removes a server's Discord status-channel mapping.
	 *
	 * @param serverId Baseline server identifier
	 * @throws SQLException if the mapping cannot be removed
	 */
	void removeDiscordStatusChannel(String serverId) throws SQLException;

	/** Stores the current Discord display name as the nickname of its linked account.
	 *
	 * @param discordId Discord user ID
	 * @param nickname current Discord display name
	 * @return {@code true} if a linked account was found and synchronized
	 * @throws SQLException if the account cannot be read or updated
	 */
	boolean updateDiscordNickname(String discordId, String nickname) throws SQLException;

	/** Registers a callback invoked with the UUID of an account that changes.
	 *
	 * @param listener callback to append to the account-change notifications
	 */
	void addAccountChangeListener(Consumer<UUID> listener);

	/** Removes a callback previously registered for account changes.
	 *
	 * @param listener callback to remove
	 */
	void removeAccountChangeListener(Consumer<UUID> listener);

	/** Registers a callback invoked with the former Discord ID after that identity is unlinked.
	 *
	 * @param listener callback to append to the Discord-unlink notifications
	 */
	void addDiscordAccountUnlinkListener(Consumer<String> listener);

	/** Removes a callback previously registered for Discord identity unlink events.
	 *
	 * @param listener callback to remove
	 */
	void removeDiscordAccountUnlinkListener(Consumer<String> listener);

	/**
	 * Describes the account selected by a linking operation and any account it replaced.
	 *
	 * @param accountId UUID of the account containing the linked identities after the operation
	 * @param replacedAccountId UUID of a merged or replaced account, or {@code null} if none was replaced
	 */
	record LinkResult(UUID accountId, UUID replacedAccountId) {
	}

	/**
	 * Discord channel and optional webhook details associated with a Baseline channel.
	 *
	 * @param channelId Discord text-channel ID
	 * @param webhookId webhook ID for outbound delivery, or {@code null} if webhooks are not configured
	 * @param webhookToken webhook token for outbound delivery, or {@code null} if webhooks are not configured
	 */
	record ChannelMapping(String channelId, String webhookId, String webhookToken) {
		public ChannelMapping {
			if (channelId == null) {
				throw new IllegalArgumentException("Discord channel mapping is missing its channel ID");
			}
		}

		/**
		 * Determines whether outbound webhook delivery is configured.
		 *
		 * @return {@code true} when both the webhook ID and token are present
		 */
		public boolean hasWebhook() {
			return webhookId != null && webhookToken != null;
		}
	}

	/**
	 * Account information exposed to the Discord adapter.
	 *
	 * @param id Baseline account UUID
	 * @param nickname optional account nickname, or {@code null} when no nickname is set
	 * @param identities linked platform identities
	 * @param roles role assignments held by the account
	 */
	record LinkedAccount(UUID id, String nickname, List<Identity> identities, List<RoleAssignment> roles) {
		public LinkedAccount {
			identities = List.copyOf(identities);
			roles = List.copyOf(roles);
		}
	}

	/**
	 * Identity linked to a Baseline account.
	 *
	 * @param platform identity provider identifier
	 * @param externalId provider-specific identity identifier
	 */
	record Identity(String platform, String externalId) {
	}

	/**
	 * Baseline role assigned to an account.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 */
	record RoleAssignment(String serverId, String roleId) {
	}
}
