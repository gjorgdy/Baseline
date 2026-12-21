package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.AdminActionAuditEntry;
import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.central.objects.ChatRelayVolume;
import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.objects.PlayerSession;
import eu.hexasis.baseline.central.objects.PlayerSessionLocation;
import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.discord.AccountStore.ChannelMapping;
import eu.hexasis.baseline.discord.AccountStore.LinkResult;
import eu.hexasis.baseline.stats.BaselineStatistics;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Persistence port used by Central application services. */
public interface AccountRepository extends AutoCloseable {
	/**
	 * Creates a new Baseline account.
	 *
	 * @param nickname optional initial nickname, or {@code null} when no nickname is set
	 * @return the UUID assigned to the new account
	 * @throws SQLException if the account cannot be persisted
	 */
	UUID create(String nickname) throws SQLException;

	/**
	 * Finds the account linked to a Discord identity, creating an account and link when none exists.
	 *
	 * @param discordId Discord user ID
	 * @return the UUID of the account linked to the Discord identity
	 * @throws SQLException if the account cannot be read, created, or linked
	 */
	UUID ensureDiscordAccount(String discordId) throws SQLException;

	/**
	 * Finds an account by its Baseline UUID.
	 *
	 * @param accountId Baseline account UUID
	 * @return the matching account, or {@code null} if no account has that UUID
	 * @throws SQLException if the account cannot be read
	 */
	Account find(UUID accountId) throws SQLException;

	/**
	 * Finds the account linked to an external platform identity.
	 *
	 * @param platform identity provider identifier, such as {@code discord}, {@code minecraft}, or {@code hytale}
	 * @param externalId provider-specific identity identifier
	 * @return the matching account, or {@code null} if the identity is not linked
	 * @throws SQLException if the account cannot be read
	 */
	Account find(String platform, String externalId) throws SQLException;

	/**
	 * Lists all accounts in their creation order.
	 *
	 * @return accounts ordered from oldest to newest
	 * @throws SQLException if the accounts cannot be read
	 */
	List<Account> list() throws SQLException;

	/**
	 * Deletes an account and its linked identities and role assignments.
	 *
	 * @param accountId Baseline account UUID
	 * @return {@code true} if an account was deleted, or {@code false} if it did not exist
	 * @throws SQLException if the account or its related data cannot be deleted
	 */
	boolean delete(UUID accountId) throws SQLException;

	/**
	 * Merges the identities and role assignments of two accounts into one surviving account.
	 * When both accounts have an identity on the same platform, the surviving account's identity is retained.
	 *
	 * @param firstAccountId UUID of the first account to merge
	 * @param secondAccountId UUID of the second account to merge
	 * @return UUID of the account that survives the merge
	 * @throws SQLException if either account cannot be read or the merge cannot be persisted
	 */
	UUID merge(UUID firstAccountId, UUID secondAccountId) throws SQLException;

	/**
	 * Checks whether an external platform identity is linked to an account.
	 *
	 * @param platform identity provider identifier
	 * @param externalId provider-specific identity identifier
	 * @return {@code true} if the identity is linked to an account
	 * @throws SQLException if the identity link cannot be checked
	 */
	boolean linkExists(String platform, String externalId) throws SQLException;

	/**
	 * Links an external platform identity to an account, replacing the account's existing identity on that platform.
	 *
	 * @param accountId Baseline account UUID
	 * @param platform identity provider identifier
	 * @param externalId provider-specific identity identifier
	 * @throws SQLException if the account or identity link cannot be persisted, including when the identity belongs to
	 *         another account
	 */
	void link(UUID accountId, String platform, String externalId) throws SQLException;

	/**
	 * Removes an external platform identity link from an account.
	 *
	 * @param accountId Baseline account UUID
	 * @param platform identity provider identifier
	 * @param externalId provider-specific identity identifier
	 * @return {@code true} if a link was removed, or {@code false} if no matching link existed
	 * @throws SQLException if the identity link cannot be removed
	 */
	boolean unlink(UUID accountId, String platform, String externalId) throws SQLException;

	/**
	 * Links a Discord identity and a game-platform identity, reporting an account replaced by the link operation.
	 *
	 * @param discordId Discord user ID
	 * @param platform game-platform identifier
	 * @param externalId platform-specific player identifier
	 * @return the resulting account UUID and, if applicable, the UUID of an account replaced by the link
	 * @throws SQLException if either identity cannot be linked
	 */
	LinkResult linkDiscordToPlatform(String discordId, String platform, String externalId) throws SQLException;

	/**
	 * Sets or replaces an account's nickname.
	 *
	 * @param accountId Baseline account UUID
	 * @param nickname new nickname to store
	 * @return {@code true} if the account exists, whether or not the nickname value changed
	 * @throws SQLException if the nickname cannot be stored
	 */
	boolean setNickname(UUID accountId, String nickname) throws SQLException;

	/**
	 * Removes the stored nickname from an account.
	 *
	 * @param accountId Baseline account UUID
	 * @return {@code true} if the account exists, whether or not it already had a nickname
	 * @throws SQLException if the nickname cannot be removed
	 */
	boolean clearNickname(UUID accountId) throws SQLException;

	/**
	 * Checks whether an account with the supplied UUID exists.
	 *
	 * @param accountId Baseline account UUID
	 * @return {@code true} if the account exists
	 * @throws SQLException if account existence cannot be checked
	 */
	boolean userExists(UUID accountId) throws SQLException;

	/**
	 * Lists every role definition, including roles that have no account assignments.
	 *
	 * @return all registered role definitions
	 * @throws SQLException if the role definitions cannot be read
	 */
	List<RoleDefinition> roleDefinitions() throws SQLException;

	/**
	 * Deletes a role definition and its assignments, mappings, and role-parent references.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if the role definition was deleted
	 * @throws SQLException if the role or its references cannot be deleted
	 */
	boolean deleteRole(String serverId, String roleId) throws SQLException;

	/**
	 * Returns the parent role assigned to each role that inherits from another role.
	 *
	 * @return mapping from child role definitions to their parent role definitions
	 * @throws SQLException if role inheritance data cannot be read
	 */
	Map<RoleDefinition, RoleDefinition> roleParents() throws SQLException;

	/**
	 * Lists role definitions together with their editable display metadata.
	 *
	 * @return all role details
	 * @throws SQLException if role details cannot be read
	 */
	List<RoleDetails> roleDetails() throws SQLException;

	/**
	 * Checks whether a game server is registered.
	 *
	 * @param serverId Baseline server identifier
	 * @return {@code true} if the server is registered
	 * @throws SQLException if server registration cannot be checked
	 */
	boolean serverExists(String serverId) throws SQLException;

	/**
	 * Checks whether a role is defined in the requested scope.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if the role is defined in that scope
	 * @throws SQLException if the role definition cannot be checked
	 */
	boolean roleExists(String serverId, String roleId) throws SQLException;

	/**
	 * Creates or registers a role definition with display metadata and priority.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param displayName role name shown to users
	 * @param color optional role color
	 * @param priority ordering priority for the role
	 * @throws SQLException if the role definition cannot be created
	 */
	void registerRole(String serverId, String roleId, String displayName, String color, int priority)
			throws SQLException;

	/**
	 * Synchronizes a role's display name and color from its Discord role.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param displayName latest Discord role name
	 * @param color latest Discord role color
	 * @return {@code true} if the stored role metadata changed
	 * @throws SQLException if the role metadata cannot be synchronized
	 */
	boolean synchronizeRoleDefinition(String serverId, String roleId, String displayName, String color)
			throws SQLException;

	/**
	 * Updates a role's display name, color, and priority.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param displayName new role name
	 * @param color new role color
	 * @param priority new ordering priority
	 * @return {@code true} if the role definition existed and was updated
	 * @throws SQLException if the role metadata cannot be updated
	 */
	boolean updateRoleDefinition(String serverId, String roleId, String displayName, String color, int priority)
			throws SQLException;

	/**
	 * Checks whether an account has the specified role assignment.
	 * Role inheritance is included when determining whether the account has the role.
	 *
	 * @param accountId Baseline account UUID
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if the account has the role assignment
	 * @throws SQLException if the assignment cannot be checked
	 */
	boolean hasRole(UUID accountId, String serverId, String roleId) throws SQLException;

	/**
	 * Assigns a role to an account.
	 *
	 * @param accountId Baseline account UUID
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @throws SQLException if the role assignment cannot be stored
	 */
	void grantRole(UUID accountId, String serverId, String roleId) throws SQLException;

	/**
	 * Revokes a role and its inherited descendant roles from an account.
	 *
	 * @param accountId Baseline account UUID
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if any matching role assignment was removed
	 * @throws SQLException if the assignments cannot be removed
	 */
	boolean revokeRole(UUID accountId, String serverId, String roleId) throws SQLException;

	/**
	 * Removes role assignments that grant whitelist access to an account on a server.
	 *
	 * @param accountId Baseline account UUID
	 * @param serverId Baseline server identifier
	 * @return {@code true} if one or more whitelist-granting assignments were removed
	 * @throws SQLException if the assignments cannot be removed
	 */
	boolean revokeWhitelistAssignments(UUID accountId, String serverId) throws SQLException;

	/**
	 * Sets the parent role inherited by a child role.
	 *
	 * @param childServerId child role scope, or {@code null} for a global role
	 * @param childRoleId child role identifier
	 * @param parentServerId parent role scope, or {@code null} for a global role
	 * @param parentRoleId parent role identifier
	 * @return {@code true} if the parent relationship changed
	 * @throws SQLException if the relationship cannot be stored
	 */
	boolean setRoleParent(String childServerId, String childRoleId, String parentServerId, String parentRoleId)
			throws SQLException;

	/**
	 * Removes the parent-role relationship for a child role.
	 *
	 * @param childServerId child role scope, or {@code null} for a global role
	 * @param childRoleId child role identifier
	 * @return {@code true} if a parent relationship was removed
	 * @throws SQLException if the relationship cannot be removed
	 */
	boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException;

	/**
	 * Maps a Baseline role to a Discord role.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @param discordRoleId Discord role ID
	 * @return {@code true} if an existing mapping was replaced; {@code false} if this created a new mapping
	 * @throws SQLException if the mapping cannot be stored
	 */
	boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException;

	/**
	 * Removes the Discord role mapping for a Baseline role.
	 *
	 * @param serverId server scope, or {@code null} for a global role
	 * @param roleId Baseline role identifier
	 * @return {@code true} if a mapping was removed
	 * @throws SQLException if the mapping cannot be removed
	 */
	boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException;

	/**
	 * Returns mappings from Baseline channels to Discord channels and outbound webhooks.
	 *
	 * @return mapping keyed by the canonical Baseline channel reference
	 * @throws SQLException if channel mappings cannot be read
	 */
	Map<String, ChannelMapping> discordChannelMappings() throws SQLException;

	/**
	 * Returns mappings from Baseline role references to Discord role IDs.
	 *
	 * @return mapping keyed by the canonical Baseline role reference
	 * @throws SQLException if role mappings cannot be read
	 */
	Map<String, String> discordRoleMappings() throws SQLException;

	/**
	 * Returns aggregate account and role-link statistics.
	 *
	 * @return current Baseline statistics
	 * @throws SQLException if the statistics cannot be read
	 */
	BaselineStatistics statistics() throws SQLException;

	/**
	 * Returns all persisted application settings keyed by setting name.
	 *
	 * @return stored setting names and values
	 * @throws SQLException if the settings cannot be read
	 */
	Map<String, String> applicationSettings() throws SQLException;

	/**
	 * Saves application settings atomically, replacing values with matching keys.
	 *
	 * @param settings setting names and values to persist
	 * @throws SQLException if the settings cannot be saved
	 */
	void saveApplicationSettings(Map<String, String> settings) throws SQLException;

	/**
	 * Records an administrative action without storing sensitive request details.
	 *
	 * @param action action identifier
	 * @param target redacted target description
	 * @param outcome redacted action outcome
	 * @param operatorIdentity identity of the operator, or {@code null} when unavailable
	 * @param sourceAddress source address, or {@code null} when unavailable
	 * @throws SQLException if the audit entry cannot be stored
	 */
	void recordAdminAction(String action, String target, String outcome, String operatorIdentity, String sourceAddress)
			throws SQLException;

	/**
	 * Returns the most recent administrative audit entries.
	 *
	 * @return recent audit entries in reverse chronological order
	 * @throws SQLException if the audit entries cannot be read
	 */
	List<AdminActionAuditEntry> recentAdminActions() throws SQLException;

	/**
	 * Reconciles a platform's current player snapshot with retained account session history.
	 *
	 * @param platform game-platform identifier
	 * @param serverId registered server identifier
	 * @param playerIpAddresses current platform player UUIDs and their numeric IP addresses, when available
	 * @param observedAtMillis time the snapshot was observed, in epoch milliseconds
	 * @return distinct IP addresses belonging to linked accounts in the snapshot
	 * @throws SQLException if the player snapshot or resulting sessions cannot be persisted
	 */
	List<String> updatePlayerSessions(String platform, String serverId, Map<UUID, String> playerIpAddresses,
			long observedAtMillis) throws SQLException;

	/**
	 * Ends every active player session associated with one server.
	 *
	 * @param serverId registered server identifier
	 * @param endedAtMillis session end time, in epoch milliseconds
	 * @throws SQLException if the active sessions cannot be updated
	 */
	void closePlayerSessions(String serverId, long endedAtMillis) throws SQLException;

	/**
	 * Ends all active player sessions.
	 *
	 * @param endedAtMillis session end time, in epoch milliseconds
	 * @throws SQLException if the active sessions cannot be updated
	 */
	void closeAllPlayerSessions(long endedAtMillis) throws SQLException;

	/**
	 * Returns the complete retained session history for one account.
	 *
	 * @param accountId Baseline account UUID
	 * @return that account's sessions, ordered newest first
	 * @throws SQLException if the session history cannot be read
	 */
	List<PlayerSession> playerSessionHistory(UUID accountId) throws SQLException;

	/**
	 * Returns sessions overlapping a time range, optionally restricted to one server and account.
	 * The start is inclusive and the end is exclusive.
	 *
	 * @param startMillis inclusive range start, in epoch milliseconds
	 * @param endMillis exclusive range end, in epoch milliseconds
	 * @param serverId optional server filter, or {@code null} for all servers
	 * @param accountId optional Baseline account filter, or {@code null} for all accounts
	 * @return sessions overlapping the requested range
	 * @throws SQLException if the sessions cannot be read
	 */
	List<PlayerSession> playerSessionsBetween(long startMillis, long endMillis, String serverId, UUID accountId)
			throws SQLException;

	/**
	 * Checks whether a numeric IP address has a cached geolocation.
	 *
	 * @param ipAddress numeric IPv4 or IPv6 address
	 * @return {@code true} if a cached location exists for the address
	 * @throws SQLException if the geolocation cache cannot be checked
	 */
	boolean hasIpGeolocation(String ipAddress) throws SQLException;

	/**
	 * Returns retained player-session IP addresses that do not yet have a cached geolocation.
	 *
	 * @return distinct numeric addresses awaiting geolocation lookup; treat these as sensitive data
	 * @throws SQLException if the pending addresses cannot be read
	 */
	List<String> playerSessionIpAddressesWithoutGeolocation() throws SQLException;

	/**
	 * Stores a privacy-rounded geolocation result for a numeric IP address.
	 *
	 * @param ipAddress numeric IPv4 or IPv6 address used for the lookup
	 * @param location rounded location data to retain
	 * @param updatedAtMillis lookup/update time, in epoch milliseconds
	 * @throws SQLException if the location cannot be stored
	 */
	void saveIpGeolocation(String ipAddress, IpGeolocation location, long updatedAtMillis) throws SQLException;

	/**
	 * Returns session counts grouped by approximate location for a time range.
	 *
	 * @param startMillis inclusive range start, in epoch milliseconds
	 * @param endMillis exclusive range end, in epoch milliseconds
	 * @param serverId optional server filter, or {@code null} for all servers
	 * @return aggregate location counts without player identifiers or IP addresses
	 * @throws SQLException if the location aggregates cannot be read
	 */
	List<PlayerSessionLocation> playerSessionLocationsBetween(long startMillis, long endMillis, String serverId)
			throws SQLException;

	/**
	 * Records aggregate chat relay and recipient-failure counts for a server and platform.
	 *
	 * @param serverId Baseline server identifier
	 * @param platform game-platform identifier
	 * @param recordedAtMillis time the counts were recorded, in epoch milliseconds
	 * @param messages number of relayed messages
	 * @param fanoutFailures number of recipients for which delivery failed
	 * @throws SQLException if the aggregate counts cannot be stored
	 */
	void recordChatRelayVolume(String serverId, String platform, long recordedAtMillis,
			long messages, long fanoutFailures) throws SQLException;

	/**
	 * Returns aggregate chat relay and recipient-failure counts for a time range.
	 *
	 * @param startMillis inclusive range start, in epoch milliseconds
	 * @param endMillis exclusive range end, in epoch milliseconds
	 * @param serverId optional server filter, or {@code null} for all servers
	 * @return aggregate relay-volume records in the requested range
	 * @throws SQLException if the aggregate counts cannot be read
	 */
	List<ChatRelayVolume> chatRelayVolume(long startMillis, long endMillis, String serverId) throws SQLException;

	/**
	 * Returns the display name of a registered server.
	 *
	 * @param serverId Baseline server identifier
	 * @return the configured server display name
	 * @throws SQLException if the name cannot be read
	 */
	String serverDisplayName(String serverId) throws SQLException;

	/**
	 * Lists all registered Baseline channels.
	 *
	 * @return registered channels, including server-scoped and global channels
	 * @throws SQLException if the channels cannot be read
	 */
	List<Channel> channels() throws SQLException;

	/**
	 * Finds a channel by scope and identifier.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @return the matching channel, or {@code null} if it is not registered
	 * @throws SQLException if the channel cannot be read
	 */
	Channel channel(String serverId, String channelId) throws SQLException;

	/**
	 * Creates a registered Baseline channel.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @param displayName channel name shown to users
	 * @throws SQLException if the channel cannot be registered
	 */
	void createChannel(String serverId, String channelId, String displayName) throws SQLException;

	/**
	 * Updates a registered channel's display name.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @param displayName new channel name
	 * @return {@code true} if the channel existed
	 * @throws SQLException if the channel name cannot be updated
	 */
	boolean updateChannelDisplayName(String serverId, String channelId, String displayName) throws SQLException;

	/**
	 * Deletes a registered channel and its Discord mapping.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @return {@code true} if the channel was deleted
	 * @throws SQLException if the channel or mapping cannot be deleted
	 */
	boolean deleteChannel(String serverId, String channelId) throws SQLException;

	/**
	 * Maps a Baseline channel to a Discord channel and outbound webhook.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @param discordChannelId Discord text-channel ID
	 * @param webhookId webhook ID for outbound delivery
	 * @param webhookToken webhook token for outbound delivery
	 * @return {@code true} if an existing mapping was replaced; {@code false} if this created a new mapping
	 * @throws SQLException if the mapping cannot be stored
	 */
	boolean linkDiscordChannel(String serverId, String channelId, String discordChannelId,
			String webhookId, String webhookToken) throws SQLException;

	/**
	 * Removes the Discord channel and webhook mapping for a Baseline channel.
	 *
	 * @param serverId server scope, or {@code null} for a global channel
	 * @param channelId Baseline channel identifier
	 * @return {@code true} if a mapping was removed
	 * @throws SQLException if the mapping cannot be removed
	 */
	boolean unlinkDiscordChannel(String serverId, String channelId) throws SQLException;

	/**
	 * Registers a game server, its initial authentication-token hash, and its general channel.
	 *
	 * @param serverId Baseline server identifier
	 * @param displayName server name shown to users
	 * @param profilePictureUrl optional server profile picture URL
	 * @param tokenHash hash of the server authentication token; never pass the raw token
	 * @param generalChannelId Baseline identifier for the server's general channel
	 * @param generalChannelName display name for the general channel
	 * @throws SQLException if the server or its initial channel cannot be registered
	 */
	void registerServer(String serverId, String displayName, String profilePictureUrl, String tokenHash,
			String generalChannelId, String generalChannelName) throws SQLException;

	/**
	 * Deletes a registered server, its server-scoped configuration, and its player-session and relay-volume history.
	 *
	 * @param serverId Baseline server identifier
	 * @return {@code true} if the server was deleted
	 * @throws SQLException if the server cannot be deleted
	 */
	boolean deleteServer(String serverId) throws SQLException;

	/**
	 * Returns the optional profile picture URL for a registered server.
	 *
	 * @param serverId Baseline server identifier
	 * @return profile picture URL, or {@code null} if none is configured or the server is unknown
	 * @throws SQLException if the URL cannot be read
	 */
	String serverProfilePictureUrl(String serverId) throws SQLException;

	/**
	 * Lists registered server IDs and their display names.
	 *
	 * @return mapping from Baseline server IDs to display names
	 * @throws SQLException if the server names cannot be read
	 */
	Map<String, String> serverDisplayNames() throws SQLException;

	/**
	 * Lists distinct game platforms bound to registered servers.
	 *
	 * @return sorted platform identifiers for connected registered servers
	 * @throws SQLException if the registered platforms cannot be read
	 */
	List<String> registeredServerPlatforms() throws SQLException;

	/**
	 * Updates the display name of a registered server.
	 *
	 * @param serverId Baseline server identifier
	 * @param displayName new server display name
	 * @return {@code true} if the server existed, whether or not the display name changed
	 * @throws SQLException if the display name cannot be updated
	 */
	boolean setServerDisplayName(String serverId, String displayName) throws SQLException;

	/**
	 * Updates or clears a registered server's profile picture URL.
	 *
	 * @param serverId Baseline server identifier
	 * @param profilePictureUrl new picture URL, or {@code null} to clear it
	 * @return {@code true} if the server existed, whether or not the profile picture URL changed
	 * @throws SQLException if the profile picture URL cannot be updated
	 */
	boolean setServerProfilePictureUrl(String serverId, String profilePictureUrl) throws SQLException;

	/**
	 * Lists configured Discord status channels keyed by Baseline server ID.
	 *
	 * @return mapping from Baseline server IDs to Discord channel IDs
	 * @throws SQLException if the mappings cannot be read
	 */
	Map<String, String> discordStatusChannels() throws SQLException;

	/**
	 * Sets the Discord channel used to display a registered server's status.
	 *
	 * @param serverId Baseline server identifier
	 * @param channelId Discord text-channel ID
	 * @throws SQLException if the status-channel mapping cannot be stored
	 */
	void setDiscordStatusChannel(String serverId, String channelId) throws SQLException;

	/**
	 * Removes the Discord status-channel mapping for a server.
	 *
	 * @param serverId Baseline server identifier
	 * @throws SQLException if the status-channel mapping cannot be removed
	 */
	void removeDiscordStatusChannel(String serverId) throws SQLException;

	/**
	 * Updates metadata reported by a connected server and binds it to its platform.
	 *
	 * @param serverId Baseline server identifier
	 * @param displayName latest server display name
	 * @param profilePictureUrl profile picture URL reported by the connection, or {@code null} to retain the stored URL
	 * @param platform game-platform identifier associated with this connection
	 * @return {@code true} if the registered server was eligible for this platform's metadata update
	 * @throws SQLException if the server metadata cannot be updated
	 */
	boolean updateConnectedServerMetadata(String serverId, String displayName, String profilePictureUrl, String platform)
			throws SQLException;

	/**
	 * Stores the hash of a server authentication token.
	 *
	 * @param serverId Baseline server identifier
	 * @param tokenHash hash of the authentication token, not the raw token
	 * @throws SQLException if the token hash cannot be stored
	 */
	void setServerAuthTokenHash(String serverId, String tokenHash) throws SQLException;

	/**
	 * Resolves the server associated with an authentication-token hash.
	 *
	 * @param tokenHash hash of the authentication token
	 * @return Baseline server identifier, or {@code null} if no server uses the hash
	 * @throws SQLException if the token hash cannot be resolved
	 */
	String serverIdByAuthTokenHash(String tokenHash) throws SQLException;

	/**
	 * Returns the game platform bound to a registered server.
	 *
	 * @param serverId Baseline server identifier
	 * @return platform identifier, or {@code null} if the server has not connected or is unknown
	 * @throws SQLException if the platform cannot be read
	 */
	String serverPlatform(String serverId) throws SQLException;

	/**
	 * Returns nicknames for linked game identities on one platform.
	 *
	 * @param platform game-platform identifier
	 * @return mapping from platform player UUIDs to their account nicknames
	 * @throws SQLException if the nicknames cannot be read
	 */
	Map<UUID, String> platformNicknames(String platform) throws SQLException;

	/**
	 * Returns all stored account nicknames keyed by Baseline account UUID.
	 *
	 * @return mapping from Baseline account UUIDs to nicknames
	 * @throws SQLException if the nicknames cannot be read
	 */
	Map<UUID, String> nicknames() throws SQLException;

	/**
	 * Returns non-default role colors for linked game identities on one platform.
	 *
	 * @param platform game-platform identifier
	 * @return mapping from platform player UUIDs to their effective non-default role colors
	 * @throws SQLException if the role colors cannot be read
	 */
	Map<UUID, String> platformRoleColors(String platform) throws SQLException;

	/**
	 * Returns linked player UUIDs that have the requested whitelist role in the selected scope.
	 *
	 * @param platform game-platform identity provider
	 * @param serverId server scope used when {@code globalOnly} is false
	 * @param roleId whitelist role identifier
	 * @param globalOnly whether to include only global assignments rather than global and server-scoped assignments
	 * @return UUIDs of linked players with the role
	 * @throws SQLException if the whitelist assignments cannot be read
	 */
	List<UUID> whitelistedPlayers(String platform, String serverId, String roleId, boolean globalOnly)
			throws SQLException;

	/**
	 * Checks whether one linked player identity has the requested whitelist role in the selected scope.
	 *
	 * @param playerId player UUID on the specified platform
	 * @param platform game-platform identity provider
	 * @param serverId server scope used when {@code globalOnly} is false
	 * @param roleId whitelist role identifier
	 * @param globalOnly whether to check only global assignments rather than global and server-scoped assignments
	 * @return {@code true} if the linked player has the requested role
	 * @throws SQLException if the whitelist assignment cannot be checked
	 */
	boolean isWhitelistedPlayer(UUID playerId, String platform, String serverId, String roleId, boolean globalOnly)
			throws SQLException;

	/**
	 * Returns the nickname for a linked platform identity, or the supplied fallback when no nickname is stored.
	 *
	 * @param platform game-platform identity provider
	 * @param playerId player UUID on that platform
	 * @param fallback value to return when the identity is unlinked or has no nickname
	 * @return stored nickname or {@code fallback}
	 * @throws SQLException if the nickname cannot be read
	 */
	String nicknameForPlatform(String platform, UUID playerId, String fallback) throws SQLException;

	/**
	 * Closes the backing persistence resource and releases its associated resources.
	 *
	 * @throws SQLException if the resource cannot be closed
	 */
	@Override
	void close() throws SQLException;
}