package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.AdminActionAuditEntry;
import eu.hexasis.baseline.central.objects.ChatRelayVolume;
import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.central.objects.Link;
import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.objects.PlayerSession;
import eu.hexasis.baseline.central.objects.PlayerSessionLocation;
import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.central.objects.UserRole;
import eu.hexasis.baseline.discord.AccountStore.ChannelMapping;
import eu.hexasis.baseline.discord.AccountStore.LinkResult;
import eu.hexasis.baseline.protocol.BaselineIpAddress;
import eu.hexasis.baseline.stats.BaselineStatistics;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SqliteAccountRepository implements AccountRepository {
	private static final int RECENT_ADMIN_AUDIT_LIMIT = 200;
	private static final long RELAY_VOLUME_BUCKET_MILLIS = 60L * 1000;
	private static final int MAX_PENDING_IP_GEOLOCATIONS = 1_000;
	private static final Set<PosixFilePermission> PRIVATE_DIRECTORY_PERMISSIONS =
			PosixFilePermissions.fromString("rwx------");
	private static final Set<PosixFilePermission> PRIVATE_FILE_PERMISSIONS =
			PosixFilePermissions.fromString("rw-------");
	private final Connection connection;
	private final RoleStore roleStore;
	private final ChannelStore channelStore;
	private long lastRelayVolumePurgeMinute = Long.MIN_VALUE;

	/**
	 * Opens the SQLite database and ensures that its tables and indexes exist.
	 *
	 * @param databasePath SQLite file path
	 * @throws SQLException if the database cannot be initialized
	 */
	public SqliteAccountRepository(Path databasePath) throws SQLException {
		this(openFileConnection(databasePath), databasePath.toAbsolutePath().normalize());
	}

	/**
	 * Creates an isolated SQLite repository whose database exists only for this process.
	 *
	 * @return an initialized in-memory repository
	 * @throws SQLException if the in-memory database cannot be initialized
	 */
	public static SqliteAccountRepository inMemory() throws SQLException {
		return new SqliteAccountRepository(DriverManager.getConnection("jdbc:sqlite::memory:"), null);
	}

	private SqliteAccountRepository(Connection connection, Path databaseFile) throws SQLException {
		this.connection = connection;
		roleStore = new RoleStore(this);
		channelStore = new ChannelStore(this);
		try {
			AccountDatabaseSchema.initialize(connection);
			purgeExpiredAdminActions(System.currentTimeMillis());
			recoverInterruptedPlayerSessions();
			purgeExpiredPlayerSessions(System.currentTimeMillis());
			purgeExpiredRelayVolume(System.currentTimeMillis());
			if (databaseFile != null) {
				restrictDatabaseFilePermissions(databaseFile);
			}
		} catch (SQLException e) {
			connection.close();
			throw e;
		}
	}

	private static Connection openFileConnection(Path databasePath) throws SQLException {
		if (databasePath == null) {
			throw new IllegalArgumentException("Database path must not be null");
		}
		Path absolutePath = databasePath.toAbsolutePath().normalize();
		Path parent = absolutePath.getParent();
		try {
			if (parent != null) {
				createPrivateDirectories(parent);
			}
			createPrivateFile(absolutePath);
		} catch (IOException e) {
			throw new SQLException("Could not create database directory " + parent, e);
		}
		return DriverManager.getConnection("jdbc:sqlite:" + absolutePath);
	}

	Connection connection() {
		return connection;
	}

	private static void createPrivateDirectories(Path path) throws IOException {
		try {
			Files.createDirectories(path, PosixFilePermissions.asFileAttribute(PRIVATE_DIRECTORY_PERMISSIONS));
		} catch (UnsupportedOperationException exception) {
			Files.createDirectories(path);
		}
	}

	private static void createPrivateFile(Path path) throws IOException {
		try {
			Files.createFile(path, PosixFilePermissions.asFileAttribute(PRIVATE_FILE_PERMISSIONS));
		} catch (FileAlreadyExistsException ignored) {
		} catch (UnsupportedOperationException exception) {
			if (!Files.exists(path)) {
				Files.createFile(path);
			}
		}
	}

	private static void restrictDatabaseFilePermissions(Path databasePath) throws SQLException {
		Path[] sensitiveFiles = {
				databasePath,
				databasePath.resolveSibling(databasePath.getFileName() + "-wal"),
				databasePath.resolveSibling(databasePath.getFileName() + "-shm")
		};
		for (Path sensitiveFile : sensitiveFiles) {
			if (Files.exists(sensitiveFile)) {
				try {
					Files.setPosixFilePermissions(sensitiveFile, PRIVATE_FILE_PERMISSIONS);
				} catch (UnsupportedOperationException ignored) {
					// Non-POSIX systems use their native file ACLs.
				} catch (IOException e) {
					throw new SQLException("Could not restrict database permissions for " + sensitiveFile, e);
				}
			}
		}
	}

	/** Inserts a user row and returns its generated UUID. */
	public synchronized UUID create(String nickname) throws SQLException {
		UUID id = UUID.randomUUID();
		insertUser(id, nickname);
		return id;
	}

	/** Creates a Discord-only account when the identity is not linked yet. */
	public synchronized UUID ensureDiscordAccount(String discordId) throws SQLException {
		return inTransaction(() -> {
			UUID existingAccountId = accountIdForLink("discord", discordId);
			if (existingAccountId != null) {
				return existingAccountId;
			}
			UUID accountId = UUID.randomUUID();
			insertUser(accountId, null);
			insertLink(accountId, "discord", discordId);
			return accountId;
		});
	}

	/** Finds one user row together with its links and roles. */
	public synchronized Account find(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT creation_order, user_id, created_at, nickname FROM users WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? loadUser(result) : null;
			}
		}
	}

	/** Finds one user by a linked identity, including its roles and other links. */
	public synchronized Account find(String platform, String externalId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT u.creation_order, u.user_id, u.created_at, u.nickname
				FROM user_links l
				JOIN users u ON u.user_id = l.user_id
				WHERE l.platform = ? AND l.external_id = ?
				""")) {
			statement.setString(1, platform);
			statement.setString(2, externalId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? loadUser(result) : null;
			}
		}
	}

	/** Lists all user rows in creation order. */
	public synchronized List<Account> list() throws SQLException {
		List<Account> users = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT creation_order, user_id, created_at, nickname FROM users ORDER BY creation_order");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				users.add(loadUser(result));
			}
		}
		return List.copyOf(users);
	}

	/** Loads each non-null nickname with its account ID. */
	public synchronized Map<UUID, String> nicknames() throws SQLException {
		Map<UUID, String> nicknames = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT user_id, nickname FROM users WHERE nickname IS NOT NULL ORDER BY creation_order");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				nicknames.put(UUID.fromString(result.getString("user_id")), result.getString("nickname"));
			}
		}
		return Map.copyOf(nicknames);
	}

	/** Moves non-conflicting links and roles to the oldest user and deletes the newer user atomically. */
	public synchronized UUID merge(UUID firstId, UUID secondId) throws SQLException {
		if (firstId.equals(secondId)) {
			return firstId;
		}
		return inTransaction(() -> {
			Account first = find(firstId);
			Account second = find(secondId);
			if (first == null || second == null) {
				throw new IllegalStateException("A user disappeared while merging accounts");
			}
			Account oldest = creationOrder(firstId) < creationOrder(secondId) ? first : second;
			Account newer = oldest.id().equals(first.id()) ? second : first;

			if (oldest.nickname() == null && newer.nickname() != null) {
				try (PreparedStatement update = connection.prepareStatement(
						"UPDATE users SET nickname = ? WHERE user_id = ?")) {
					update.setString(1, newer.nickname());
					update.setString(2, oldest.id().toString());
					update.executeUpdate();
				}
			}
			try (PreparedStatement deleteDuplicatePlatformLinks = connection.prepareStatement("""
						DELETE FROM user_links
						WHERE user_id = ? AND platform IN (
							SELECT platform FROM user_links WHERE user_id = ?
						)
						""");
				PreparedStatement moveLinks = connection.prepareStatement(
						"UPDATE user_links SET user_id = ? WHERE user_id = ?");
				PreparedStatement moveRoles = connection.prepareStatement("""
						INSERT OR IGNORE INTO user_roles(user_id, role_key, server_id, role_id, granted_at)
						SELECT ?, role_key, server_id, role_id, granted_at FROM user_roles WHERE user_id = ?
						""");
					PreparedStatement deleteRoles = connection.prepareStatement(
							"DELETE FROM user_roles WHERE user_id = ?");
					PreparedStatement transferSessions = connection.prepareStatement(
							"UPDATE player_sessions SET user_id = ? WHERE user_id = ?");
					PreparedStatement deleteUser = connection.prepareStatement(
						"DELETE FROM users WHERE user_id = ?")) {
				deleteDuplicatePlatformLinks.setString(1, newer.id().toString());
				deleteDuplicatePlatformLinks.setString(2, oldest.id().toString());
				deleteDuplicatePlatformLinks.executeUpdate();
				moveLinks.setString(1, oldest.id().toString());
				moveLinks.setString(2, newer.id().toString());
				moveLinks.executeUpdate();
				moveRoles.setString(1, oldest.id().toString());
				moveRoles.setString(2, newer.id().toString());
				moveRoles.executeUpdate();
				deleteRoles.setString(1, newer.id().toString());
				deleteRoles.executeUpdate();
				transferSessions.setString(1, oldest.id().toString());
				transferSessions.setString(2, newer.id().toString());
				transferSessions.executeUpdate();
				deleteUser.setString(1, newer.id().toString());
				deleteUser.executeUpdate();
			}
			return oldest.id();
		});
	}

	public synchronized boolean unlinkDiscordChannel(String serverId, String channelId) throws SQLException {
		return channelStore.unlinkDiscordChannel(serverId, channelId);
	}

	/** Replaces an account's identity on one platform atomically. */
	public synchronized void link(UUID userId, String platform, String externalId) throws SQLException {
		inTransaction(() -> {
			try (PreparedStatement statement = connection.prepareStatement(
					"DELETE FROM user_links WHERE user_id = ? AND platform = ?")) {
				statement.setString(1, userId.toString());
				statement.setString(2, platform);
				statement.executeUpdate();
			}
			insertLink(userId, platform, externalId);
			return null;
		});
	}

	/** Links a Discord identity and game identity atomically, replacing that account's previous game identity if needed. */
	public synchronized LinkResult linkDiscordToPlatform(String discordId, String platform, String externalId)
			throws SQLException {
		return inTransaction(() -> {
			UUID discordAccount = accountIdForLink("discord", discordId);
			UUID platformAccount = accountIdForLink(platform, externalId);
			UUID accountId = discordAccount != null ? discordAccount : platformAccount;
			if (accountId == null) {
				accountId = UUID.randomUUID();
				insertUser(accountId, null);
			}
			try (PreparedStatement deletePreviousPlatformLinks = connection.prepareStatement("""
					DELETE FROM user_links
					WHERE user_id = ? AND platform = ? AND external_id <> ?
					""")) {
				deletePreviousPlatformLinks.setString(1, accountId.toString());
				deletePreviousPlatformLinks.setString(2, platform);
				deletePreviousPlatformLinks.setString(3, externalId);
				deletePreviousPlatformLinks.executeUpdate();
			}
			if (discordAccount == null) {
				insertLink(accountId, "discord", discordId);
			}
			if (platformAccount == null) {
				insertLink(accountId, platform, externalId);
			} else if (!platformAccount.equals(accountId)) {
				try (PreparedStatement statement = connection.prepareStatement("""
						UPDATE user_links SET user_id = ?, linked_at = ?
						WHERE platform = ? AND external_id = ?
						""")) {
					statement.setString(1, accountId.toString());
					statement.setLong(2, System.currentTimeMillis());
					statement.setString(3, platform);
					statement.setString(4, externalId);
					if (statement.executeUpdate() != 1) {
						throw new SQLException(platform + " link changed while linking Discord account");
					}
				}
				return new LinkResult(accountId, platformAccount);
			}
			return new LinkResult(accountId, null);
		});
	}

	/** Links both a Discord identity and Minecraft UUID in one transaction. */
	public synchronized LinkResult linkDiscordToMinecraft(String discordId, String minecraftId) throws SQLException {
		return linkDiscordToPlatform(discordId, "minecraft", minecraftId);
	}

	public synchronized boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException {
		return roleStore.unlinkDiscordRole(serverId, roleId);
	}

	public synchronized boolean setRoleParent(
			String childServerId, String childRoleId, String parentServerId, String parentRoleId)
			throws SQLException {
		return roleStore.setRoleParent(childServerId, childRoleId, parentServerId, parentRoleId);
	}

	public synchronized boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException {
		return roleStore.removeRoleParent(childServerId, childRoleId);
	}

	private UUID accountIdForLink(String platform, String externalId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT user_id FROM user_links WHERE platform = ? AND external_id = ?")) {
			statement.setString(1, platform);
			statement.setString(2, externalId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? UUID.fromString(result.getString(1)) : null;
			}
		}
	}

	private void insertLink(UUID userId, String platform, String externalId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO user_links(platform, external_id, user_id, linked_at) VALUES (?, ?, ?, ?)")) {
			statement.setString(1, platform);
			statement.setString(2, externalId);
			statement.setString(3, userId.toString());
			statement.setLong(4, System.currentTimeMillis());
			statement.executeUpdate();
		}
	}

	private void insertUser(UUID userId, String nickname) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO users(user_id, created_at, nickname) VALUES (?, ?, ?)")) {
			statement.setString(1, userId.toString());
			statement.setLong(2, System.currentTimeMillis());
			statement.setString(3, nickname);
			statement.executeUpdate();
		}
	}

	public synchronized List<Channel> channels() throws SQLException {
		return channelStore.list();
	}

	public synchronized Channel channel(String serverId, String channelId) throws SQLException {
		return channelStore.find(serverId, channelId);
	}

	public synchronized void createChannel(String serverId, String channelId, String displayName) throws SQLException {
		channelStore.create(serverId, channelId, displayName);
	}

	public synchronized boolean updateChannelDisplayName(String serverId, String channelId, String displayName)
			throws SQLException {
		return channelStore.updateDisplayName(serverId, channelId, displayName);
	}

	public synchronized boolean deleteChannel(String serverId, String channelId) throws SQLException {
		return channelStore.delete(serverId, channelId);
	}

	public synchronized boolean linkDiscordChannel(String serverId, String channelId,
			String discordChannelId, String webhookId, String webhookToken) throws SQLException {
		return channelStore.linkDiscordChannel(serverId, channelId, discordChannelId, webhookId, webhookToken);
	}

	public synchronized boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException {
		return roleStore.linkDiscordRole(serverId, roleId, discordRoleId);
	}

	public synchronized Map<String, ChannelMapping> discordChannelMappings() throws SQLException {
		return channelStore.discordChannelMappings();
	}

	public synchronized Map<String, String> discordRoleMappings() throws SQLException {
		return roleStore.discordRoleMappings();
	}

	/** Deletes one linked identity and reports whether a row was removed. */
	public synchronized boolean unlink(UUID userId, String platform, String externalId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				DELETE FROM user_links
				WHERE user_id = ? AND platform = ? AND external_id = ?
				""")) {
			statement.setString(1, userId.toString());
			statement.setString(2, platform);
			statement.setString(3, externalId);
			return statement.executeUpdate() != 0;
		}
	}

	/** Deletes a user row, cascading to all linked identities and role assignments. */
	public synchronized boolean delete(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	/** Updates a user's nickname and reports whether the user row existed. */
	public synchronized boolean setNickname(UUID userId, String nickname) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE users SET nickname = ? WHERE user_id = ?")) {
			statement.setString(1, nickname);
			statement.setString(2, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	/** Clears a user's nickname and reports whether the user row existed. */
	public synchronized boolean clearNickname(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE users SET nickname = NULL WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	/** Inserts a registered server row and its initial general channel atomically. */
	public synchronized void registerServer(
			String serverId, String displayName, String profilePictureUrl, String authTokenHash,
			String generalChannelId, String generalChannelDisplayName)
			throws SQLException {
		inTransaction(() -> {
			try (PreparedStatement statement = connection.prepareStatement("""
					INSERT INTO servers(server_id, display_name, profile_picture_url, auth_token_hash, created_at)
					VALUES (?, ?, ?, ?, ?)
					""")) {
				statement.setString(1, serverId);
				statement.setString(2, displayName);
				statement.setString(3, profilePictureUrl);
				statement.setString(4, authTokenHash);
				statement.setLong(5, System.currentTimeMillis());
				statement.executeUpdate();
			}
			channelStore.create(serverId, generalChannelId, generalChannelDisplayName);
			return null;
		});
	}

	/** Deletes a registered server and purges its retained player sessions and relay-volume history. */
	public synchronized boolean deleteServer(String serverId) throws SQLException {
		return inTransaction(() -> {
			try (PreparedStatement statement = connection.prepareStatement("DELETE FROM servers WHERE server_id = ?")) {
				statement.setString(1, serverId);
				if (statement.executeUpdate() == 0) {
					return false;
				}
			}
			purgeDeletedServerHistory(serverId);
			return true;
		});
	}

	private void purgeDeletedServerHistory(String serverId) throws SQLException {
		try (PreparedStatement sessions = connection.prepareStatement(
				"DELETE FROM player_sessions WHERE server_id = ?");
				PreparedStatement relayVolume = connection.prepareStatement("""
						DELETE FROM relay_volume_minutely
						WHERE server_id = ? OR (server_id = ? AND NOT EXISTS (
							SELECT 1 FROM servers WHERE server_id = ?
						))
						""")) {
			sessions.setString(1, serverId);
			sessions.executeUpdate();
			relayVolume.setString(1, serverId);
			relayVolume.setString(2, serverId + AccountService.IMAGE_SHARE_SERVER_ID_SUFFIX);
			relayVolume.setString(3, serverId + AccountService.IMAGE_SHARE_SERVER_ID_SUFFIX);
			relayVolume.executeUpdate();
		}
	}

	/** Returns a registered server's profile picture URL, or null when unset. */
	public synchronized String serverProfilePictureUrl(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT profile_picture_url FROM servers WHERE server_id = ?")) {
			statement.setString(1, serverId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : null;
			}
		}
	}

	public synchronized String serverDisplayName(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT display_name FROM servers WHERE server_id = ?")) {
			statement.setString(1, serverId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : null;
			}
		}
	}

	public synchronized Map<String, String> serverDisplayNames() throws SQLException {
		Map<String, String> servers = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT server_id, display_name FROM servers ORDER BY server_id");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				servers.put(result.getString("server_id"), result.getString("display_name"));
			}
		}
		return Map.copyOf(servers);
	}

	public synchronized List<String> registeredServerPlatforms() throws SQLException {
		List<String> platforms = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT DISTINCT platform FROM servers WHERE platform IS NOT NULL ORDER BY platform");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				platforms.add(result.getString("platform"));
			}
		}
		return List.copyOf(platforms);
	}

	public synchronized Map<String, String> discordStatusChannels() throws SQLException {
		Map<String, String> channels = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT server_id, discord_channel_id FROM discord_status_channels");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				channels.put(result.getString("server_id"), result.getString("discord_channel_id"));
			}
		}
		return Map.copyOf(channels);
	}

	public synchronized void setDiscordStatusChannel(String serverId, String discordChannelId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO discord_status_channels(server_id, discord_channel_id)
				VALUES (?, ?)
				ON CONFLICT(server_id) DO UPDATE SET discord_channel_id = excluded.discord_channel_id
				""")) {
			statement.setString(1, serverId);
			statement.setString(2, discordChannelId);
			statement.executeUpdate();
		}
	}

	public synchronized void removeDiscordStatusChannel(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM discord_status_channels WHERE server_id = ?")) {
			statement.setString(1, serverId);
			statement.executeUpdate();
		}
	}

	public synchronized boolean setServerProfilePictureUrl(String serverId, String profilePictureUrl)
			throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE servers SET profile_picture_url = ? WHERE server_id = ?")) {
			statement.setString(1, profilePictureUrl);
			statement.setString(2, serverId);
			return statement.executeUpdate() != 0;
		}
	}

	public synchronized boolean updateConnectedServerMetadata(
			String serverId, String displayName, String profilePictureUrl, String platform) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE servers SET display_name = ?, profile_picture_url = COALESCE(?, profile_picture_url), "
						+ "platform = COALESCE(platform, ?) "
						+ "WHERE server_id = ? AND (platform IS NULL OR platform = ?)")) {
			statement.setString(1, displayName);
			statement.setString(2, profilePictureUrl);
			statement.setString(3, platform);
			statement.setString(4, serverId);
			statement.setString(5, platform);
			return statement.executeUpdate() != 0;
		}
	}

	public synchronized boolean setServerDisplayName(String serverId, String displayName) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE servers SET display_name = ? WHERE server_id = ?")) {
			statement.setString(1, displayName);
			statement.setString(2, serverId);
			return statement.executeUpdate() != 0;
		}
	}

	public synchronized String serverIdByAuthTokenHash(String tokenHash) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT server_id FROM servers WHERE auth_token_hash = ?")) {
			statement.setString(1, tokenHash);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : null;
			}
		}
	}

	public synchronized String serverPlatform(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT platform FROM servers WHERE server_id = ?")) {
			statement.setString(1, serverId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString("platform") : null;
			}
		}
	}

	public synchronized void setServerAuthTokenHash(String serverId, String tokenHash) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE servers SET auth_token_hash = ? WHERE server_id = ?")) {
			statement.setString(1, tokenHash);
			statement.setString(2, serverId);
			if (statement.executeUpdate() != 1) {
				throw new SQLException("Server disappeared while updating its authentication token");
			}
		}
	}

	/** Inserts a role definition for a server. */
	public synchronized void registerRole(
			String serverId, String roleSlug, String displayName, String color, int priority) throws SQLException {
		roleStore.registerRole(serverId, roleSlug, displayName, color, priority);
	}

	/** Deletes a role definition and its assignments, hierarchy links, and Discord mapping. */
	public synchronized boolean deleteRole(String serverId, String roleId) throws SQLException {
		return roleStore.deleteRole(serverId, roleId);
	}

	public synchronized boolean synchronizeRoleDefinition(
			String serverId, String roleId, String displayName, String color) throws SQLException {
		return roleStore.synchronizeRoleDefinition(serverId, roleId, displayName, color);
	}

	/** Inserts a role assignment. */
	public synchronized void grantRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		roleStore.grantRole(userId, serverId, roleSlug);
	}

	/** Removes a role assignment and reports whether it existed. */
	public synchronized boolean revokeRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		return roleStore.revokeRole(userId, serverId, roleSlug);
	}

	/** Removes role assignments that grant the whitelist role in the requested server scope. */
	public synchronized boolean revokeWhitelistAssignments(UUID userId, String serverId) throws SQLException {
		return roleStore.revokeWhitelistAssignments(userId, serverId);
	}

	/** Checks whether a user has the specified role directly or through a child role. */
	public synchronized boolean hasRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		return roleStore.hasRole(userId, serverId, roleSlug);
	}

	/** Returns linked game identities with a global or server-specific whitelist assignment. */
	public synchronized List<UUID> whitelistedPlayers(String platform, String serverId) throws SQLException {
		return whitelistedPlayers(platform, serverId, "whitelist", false);
	}

	public synchronized List<UUID> whitelistedPlayers(
			String platform, String serverId, String roleId, boolean globalOnly)
			throws SQLException {
		return roleStore.whitelistedPlayers(platform, serverId, roleId, globalOnly);
	}

	/** Checks whether one linked game identity has global or server-specific whitelist access. */
	public synchronized boolean isWhitelistedPlayer(UUID playerId, String platform, String serverId) throws SQLException {
		return isWhitelistedPlayer(playerId, platform, serverId, "whitelist", false);
	}

	public synchronized boolean isWhitelistedPlayer(
			UUID playerId, String platform, String serverId, String roleId, boolean globalOnly) throws SQLException {
		return roleStore.isWhitelistedPlayer(playerId, platform, serverId, roleId, globalOnly);
	}

	/** Returns a linked game user's nickname or the provided fallback. */
	public synchronized String nicknameForPlatform(String platform, UUID playerId, String fallback) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT u.nickname
				FROM user_links l JOIN users u ON u.user_id = l.user_id
				WHERE l.platform = ? AND l.external_id = ? AND u.nickname IS NOT NULL
				""")) {
			statement.setString(1, platform);
			statement.setString(2, playerId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : fallback;
			}
		}
	}

	/** Loads the nicknames of all linked game identities for one platform. */
	public synchronized Map<UUID, String> platformNicknames(String platform) throws SQLException {
		Map<UUID, String> nicknames = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT l.external_id, u.nickname
				FROM user_links l JOIN users u ON u.user_id = l.user_id
				WHERE l.platform = ? AND u.nickname IS NOT NULL
				ORDER BY l.linked_at, l.external_id
				""")) {
			statement.setString(1, platform);
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					nicknames.put(UUID.fromString(result.getString(1)), result.getString(2));
				}
			}
		}
		return Map.copyOf(nicknames);
	}

	/** Loads the highest-priority assigned role color for every linked game identity. */
	public synchronized Map<UUID, String> platformRoleColors(String platform) throws SQLException {
		return roleStore.roleColors(platform);
	}

	/** Loads the links and role assignments associated with the current user row. */
	private Account loadUser(ResultSet result) throws SQLException {
		UUID id = UUID.fromString(result.getString("user_id"));
		List<Link> links = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT platform, external_id, linked_at FROM user_links
				WHERE user_id = ? ORDER BY platform, external_id
				""")) {
			statement.setString(1, id.toString());
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					links.add(new Link(rows.getString("platform"), rows.getString("external_id"),
							rows.getLong("linked_at")));
				}
			}
		}
		List<UserRole> roles = roleStore.rolesForUser(id);
		return new Account(id, result.getLong("created_at"), result.getString("nickname"), links, roles);
	}

	/** Reads the stable insertion order used to choose the surviving account during a merge. */
	private long creationOrder(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT creation_order FROM users WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			try (ResultSet result = statement.executeQuery()) {
				if (!result.next()) {
					throw new IllegalStateException("A user disappeared while merging accounts");
				}
				return result.getLong(1);
			}
		}
	}

	/** Reconciles one server snapshot, storing sessions only for linked identities on the server's platform. */
	public synchronized List<String> updatePlayerSessions(
			String platform, String serverId, Map<UUID, String> playerIpAddresses, long observedAtMillis)
			throws SQLException {
		Set<String> observedIpAddresses = new HashSet<>();
		inTransaction(() -> {
			Set<UUID> currentUsers = new HashSet<>();
			Map<UUID, String> currentUserIpAddresses = new HashMap<>();
			try (PreparedStatement findLinkedUser = connection.prepareStatement(
					"SELECT user_id FROM user_links WHERE platform = ? AND external_id = ?")) {
				for (UUID minecraftPlayerId : playerIpAddresses.keySet()) {
					String ipAddress = playerIpAddresses.get(minecraftPlayerId);
					if (ipAddress != null && !BaselineIpAddress.isValid(ipAddress)) {
						throw new IllegalArgumentException("Player IP addresses must be valid IPv4 or IPv6 literals");
					}
					findLinkedUser.setString(1, platform);
					findLinkedUser.setString(2, minecraftPlayerId.toString());
					try (ResultSet result = findLinkedUser.executeQuery()) {
						if (result.next()) {
							UUID userId = UUID.fromString(result.getString("user_id"));
							currentUsers.add(userId);
							if (ipAddress != null) {
								currentUserIpAddresses.putIfAbsent(userId, ipAddress);
								observedIpAddresses.add(ipAddress);
							}
						}
					}
				}
			}

			Map<UUID, List<Long>> activeSessions = new HashMap<>();
			try (PreparedStatement statement = connection.prepareStatement(
					"SELECT session_id, user_id FROM player_sessions WHERE server_id = ? AND ended_at IS NULL")) {
				statement.setString(1, serverId);
				try (ResultSet result = statement.executeQuery()) {
					while (result.next()) {
						activeSessions.computeIfAbsent(UUID.fromString(result.getString("user_id")),
								ignored -> new ArrayList<>()).add(result.getLong("session_id"));
					}
				}
			}

			try (PreparedStatement updateLastSeen = connection.prepareStatement(
					"UPDATE player_sessions SET last_seen_at = MAX(last_seen_at, ?), "
							+ "ip_address = COALESCE(ip_address, ?) WHERE session_id = ?");
					PreparedStatement closeSession = connection.prepareStatement(
							"UPDATE player_sessions SET ended_at = MAX(started_at, last_seen_at, ?) "
									+ "WHERE session_id = ? AND ended_at IS NULL");
					PreparedStatement insertSession = connection.prepareStatement("""
						INSERT INTO player_sessions (user_id, server_id, started_at, last_seen_at, ip_address)
						VALUES (?, ?, ?, ?, ?)
						""")) {
				for (Map.Entry<UUID, List<Long>> activeSession : activeSessions.entrySet()) {
					for (long sessionId : activeSession.getValue()) {
						if (currentUsers.contains(activeSession.getKey())) {
							updateLastSeen.setLong(1, observedAtMillis);
							updateLastSeen.setString(2, currentUserIpAddresses.get(activeSession.getKey()));
							updateLastSeen.setLong(3, sessionId);
							updateLastSeen.executeUpdate();
						} else {
							closeSession.setLong(1, observedAtMillis);
							closeSession.setLong(2, sessionId);
							closeSession.executeUpdate();
						}
					}
				}
				for (UUID userId : currentUsers) {
					if (activeSessions.containsKey(userId)) {
						continue;
					}
					insertSession.setString(1, userId.toString());
					insertSession.setString(2, serverId);
					insertSession.setLong(3, observedAtMillis);
					insertSession.setLong(4, observedAtMillis);
					insertSession.setString(5, currentUserIpAddresses.get(userId));
					insertSession.executeUpdate();
				}
			}
			return null;
		});
		purgeExpiredPlayerSessions(observedAtMillis);
		return List.copyOf(observedIpAddresses);
	}

	/** Closes active sessions for one disconnected game server. */
	public synchronized void closePlayerSessions(String serverId, long endedAtMillis) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				UPDATE player_sessions SET ended_at = MAX(started_at, last_seen_at, ?)
				WHERE server_id = ? AND ended_at IS NULL
				""")) {
			statement.setLong(1, endedAtMillis);
			statement.setString(2, serverId);
			statement.executeUpdate();
		}
		purgeExpiredPlayerSessions(endedAtMillis);
	}

	/** Closes every active session during central shutdown. */
	public synchronized void closeAllPlayerSessions(long endedAtMillis) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE player_sessions SET ended_at = MAX(started_at, last_seen_at, ?) WHERE ended_at IS NULL")) {
			statement.setLong(1, endedAtMillis);
			statement.executeUpdate();
		}
		purgeExpiredPlayerSessions(endedAtMillis);
	}

	/** Returns stored session history for one Baseline user, newest session first. */
	public synchronized List<PlayerSession> playerSessionHistory(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT user_id, server_id, started_at, ended_at, last_seen_at, ip_address
				FROM player_sessions WHERE user_id = ?
				ORDER BY started_at DESC, session_id DESC
				""")) {
			statement.setString(1, userId.toString());
			return readPlayerSessions(statement);
		}
	}

	/** Loads retained sessions overlapping a requested period, optionally limited to one server. */
	public synchronized List<PlayerSession> playerSessionsBetween(long startMillis, long endMillis, String serverId)
			throws SQLException {
		return playerSessionsBetween(startMillis, endMillis, serverId, null);
	}

	/** Loads retained sessions overlapping a requested period, optionally limited to one user and server. */
	public synchronized List<PlayerSession> playerSessionsBetween(
			long startMillis, long endMillis, String serverId, UUID userId) throws SQLException {
		String query = """
				SELECT user_id, server_id, started_at, ended_at, last_seen_at, ip_address
				FROM player_sessions WHERE started_at < ? AND (ended_at IS NULL OR ended_at > ?)
				""";
		if (serverId != null) {
			query += " AND server_id = ?";
		}
		if (userId != null) {
			query += " AND user_id = ?";
		}
		query += " ORDER BY started_at, session_id";
		try (PreparedStatement statement = connection.prepareStatement(query)) {
			statement.setLong(1, endMillis);
			statement.setLong(2, startMillis);
			int parameterIndex = 3;
			if (serverId != null) {
				statement.setString(parameterIndex++, serverId);
			}
			if (userId != null) {
				statement.setString(parameterIndex, userId.toString());
			}
			return readPlayerSessions(statement);
		}
	}

	/** Returns whether a cached location exists for one player-session IP address. */
	public synchronized boolean hasIpGeolocation(String ipAddress) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM ip_geolocations WHERE ip_address = ?")) {
			statement.setString(1, ipAddress);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Returns retained session IPs that still need a geolocation lookup. */
	public synchronized List<String> playerSessionIpAddressesWithoutGeolocation() throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT DISTINCT session.ip_address
				FROM player_sessions session
				LEFT JOIN ip_geolocations location ON location.ip_address = session.ip_address
				WHERE session.ip_address IS NOT NULL AND location.ip_address IS NULL
				ORDER BY session.ip_address
				LIMIT ?
			""")) {
			statement.setInt(1, MAX_PENDING_IP_GEOLOCATIONS);
			List<String> ipAddresses = new ArrayList<>();
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					ipAddresses.add(result.getString("ip_address"));
				}
			}
			return List.copyOf(ipAddresses);
		}
	}

	/** Stores a location only while at least one retained player session uses its address. */
	public synchronized void saveIpGeolocation(String ipAddress, IpGeolocation location, long updatedAtMillis)
			throws SQLException {
		try (PreparedStatement session = connection.prepareStatement(
				"SELECT 1 FROM player_sessions WHERE ip_address = ? LIMIT 1")) {
			session.setString(1, ipAddress);
			try (ResultSet result = session.executeQuery()) {
				if (!result.next()) {
					return;
				}
			}
		}
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO ip_geolocations
					(ip_address, city, region, country, country_code, latitude, longitude, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT(ip_address) DO UPDATE SET
					city = excluded.city,
					region = excluded.region,
					country = excluded.country,
					country_code = excluded.country_code,
					latitude = excluded.latitude,
					longitude = excluded.longitude,
					updated_at = excluded.updated_at
				""")) {
			statement.setString(1, ipAddress);
			statement.setString(2, location.city());
			statement.setString(3, location.region());
			statement.setString(4, location.country());
			statement.setString(5, location.countryCode());
			statement.setDouble(6, location.latitude());
			statement.setDouble(7, location.longitude());
			statement.setLong(8, updatedAtMillis);
			statement.executeUpdate();
		}
	}

	/** Aggregates geolocated player sessions over an interval without selecting player or IP identifiers. */
	public synchronized List<PlayerSessionLocation> playerSessionLocationsBetween(
			long startMillis, long endMillis, String serverId) throws SQLException {
		String query = """
				SELECT location.city, location.region, location.country, location.country_code,
					location.latitude, location.longitude, COUNT(session.session_id) AS session_count,
					COUNT(DISTINCT session.user_id) AS player_count
				FROM player_sessions session
				JOIN ip_geolocations location ON location.ip_address = session.ip_address
				WHERE session.started_at < ? AND (session.ended_at IS NULL OR session.ended_at > ?)
				""";
		if (serverId != null) {
			query += " AND session.server_id = ?";
		}
		query += " GROUP BY location.city, location.region, location.country, location.country_code, "
				+ "location.latitude, location.longitude "
				+ "ORDER BY session_count DESC, location.country, location.city";
		try (PreparedStatement statement = connection.prepareStatement(query)) {
			statement.setLong(1, endMillis);
			statement.setLong(2, startMillis);
			if (serverId != null) {
				statement.setString(3, serverId);
			}
			List<PlayerSessionLocation> locations = new ArrayList<>();
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					locations.add(new PlayerSessionLocation(
							result.getString("city"), result.getString("region"), result.getString("country"),
							result.getString("country_code"), result.getDouble("latitude"),
							result.getDouble("longitude"), result.getLong("session_count"),
							result.getLong("player_count")));
				}
			}
			return List.copyOf(locations);
		}
	}

	private static List<PlayerSession> readPlayerSessions(PreparedStatement statement) throws SQLException {
		List<PlayerSession> sessions = new ArrayList<>();
		try (ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				long endedAt = result.getLong("ended_at");
				Long endedAtMillis = result.wasNull() ? null : endedAt;
				sessions.add(new PlayerSession(
						UUID.fromString(result.getString("user_id")),
						result.getString("server_id"),
						result.getLong("started_at"),
						endedAtMillis,
						result.getLong("last_seen_at"),
						result.getString("ip_address")));
			}
		}
		return List.copyOf(sessions);
	}

	private void recoverInterruptedPlayerSessions() throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				UPDATE player_sessions SET ended_at = MAX(started_at, last_seen_at)
				WHERE ended_at IS NULL
				""")) {
			statement.executeUpdate();
		}
	}

	private void purgeExpiredPlayerSessions(long nowMillis) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				DELETE FROM player_sessions
				WHERE ended_at IS NOT NULL AND ended_at < ?
				""")) {
			statement.setLong(1, nowMillis - AccountService.RETENTION_PERIOD_MILLIS);
			statement.executeUpdate();
		}
	}

	/** Records aggregate chat and per-recipient relay failures without persisting message content. */
	public synchronized void recordChatRelayVolume(
			String serverId, String platform, long recordedAtMillis, long messages, long fanoutFailures)
			throws SQLException {
		long bucketStart = Math.floorDiv(recordedAtMillis, RELAY_VOLUME_BUCKET_MILLIS) * RELAY_VOLUME_BUCKET_MILLIS;
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO relay_volume_minutely (minute_start, server_id, platform, message_count, fanout_failures)
				VALUES (?, ?, ?, ?, ?)
				ON CONFLICT(minute_start, server_id, platform) DO UPDATE SET
					message_count = message_count + excluded.message_count,
					fanout_failures = fanout_failures + excluded.fanout_failures
				""")) {
			statement.setLong(1, bucketStart);
			statement.setString(2, serverId);
			statement.setString(3, platform);
			statement.setLong(4, messages);
			statement.setLong(5, fanoutFailures);
			statement.executeUpdate();
		}
		if (bucketStart != lastRelayVolumePurgeMinute) {
			purgeExpiredRelayVolume(recordedAtMillis);
			lastRelayVolumePurgeMinute = bucketStart;
		}
	}

	/** Loads aggregate chat volume for a selected period, grouped by source server and platform. */
	public synchronized List<ChatRelayVolume> chatRelayVolume(long startMillis, long endMillis, String serverId)
			throws SQLException {
		long firstBucket = Math.floorDiv(startMillis, RELAY_VOLUME_BUCKET_MILLIS) * RELAY_VOLUME_BUCKET_MILLIS;
		String query = """
				SELECT server_id, platform, SUM(message_count) AS messages, SUM(fanout_failures) AS failures
				FROM relay_volume_minutely
				WHERE minute_start >= ? AND minute_start < ?
				""";
		if (serverId != null) {
			query += " AND server_id = ?";
		}
		query += " GROUP BY server_id, platform ORDER BY server_id, platform";
		List<ChatRelayVolume> volume = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(query)) {
			statement.setLong(1, firstBucket);
			statement.setLong(2, endMillis);
			if (serverId != null) {
				statement.setString(3, serverId);
			}
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					volume.add(new ChatRelayVolume(
							result.getString("server_id"),
							result.getString("platform"),
							result.getLong("messages"),
							result.getLong("failures")));
				}
			}
		}
		return List.copyOf(volume);
	}

	private void purgeExpiredRelayVolume(long nowMillis) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM relay_volume_minutely WHERE minute_start < ?")) {
			statement.setLong(1, nowMillis - AccountService.RETENTION_PERIOD_MILLIS);
			statement.executeUpdate();
		}
	}

	/** Persists one administrative action outcome and removes records beyond the retention period. */
	public synchronized void recordAdminAction(
			String action, String target, String outcome, String operatorIdentity, String sourceAddress)
			throws SQLException {
		long occurredAt = System.currentTimeMillis();
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO admin_action_audit (
					occurred_at, action, target, outcome, operator_identity, source_address
				) VALUES (?, ?, ?, ?, ?, ?)
				""")) {
			statement.setLong(1, occurredAt);
			statement.setString(2, action);
			statement.setString(3, target);
			statement.setString(4, outcome);
			statement.setString(5, operatorIdentity);
			statement.setString(6, sourceAddress);
			statement.executeUpdate();
		}
		purgeExpiredAdminActions(occurredAt);
	}

	/** Returns recent administrative actions, pruning expired records before reading. */
	public synchronized List<AdminActionAuditEntry> recentAdminActions() throws SQLException {
		purgeExpiredAdminActions(System.currentTimeMillis());
		List<AdminActionAuditEntry> entries = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT audit_id, occurred_at, action, target, outcome, operator_identity, source_address
				FROM admin_action_audit
				ORDER BY occurred_at DESC, audit_id DESC
				LIMIT ?
				""")) {
			statement.setInt(1, RECENT_ADMIN_AUDIT_LIMIT);
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					entries.add(new AdminActionAuditEntry(
							result.getLong("audit_id"),
							Instant.ofEpochMilli(result.getLong("occurred_at")),
							result.getString("action"),
							result.getString("target"),
							result.getString("outcome"),
							result.getString("operator_identity"),
							result.getString("source_address")));
				}
			}
		}
		return List.copyOf(entries);
	}

	private void purgeExpiredAdminActions(long now) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM admin_action_audit WHERE occurred_at < ?")) {
			statement.setLong(1, now - AccountService.RETENTION_PERIOD_MILLIS);
			statement.executeUpdate();
		}
	}

	/** Reports whether a user row with the given UUID exists. */
	public synchronized boolean userExists(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM users WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Reports whether a server row with the given ID exists. */
	public synchronized boolean serverExists(String serverId) throws SQLException {
		return exists("SELECT 1 FROM servers WHERE server_id = ?", serverId);
	}

	/** Lists all role definitions, including roles without assignments. */
	public synchronized List<RoleDefinition> roleDefinitions() throws SQLException {
		return roleStore.roleDefinitions();
	}

	/** Lists each child role and its single inherited parent role. */
	public synchronized Map<RoleDefinition, RoleDefinition> roleParents() throws SQLException {
		return roleStore.roleParents();
	}

	/** Lists role definitions with their editable display metadata. */
	public synchronized List<RoleDetails> roleDetails() throws SQLException {
		return roleStore.roleDetails();
	}

	public synchronized boolean updateRoleDefinition(
			String serverId, String roleId, String displayName, String color, int priority) throws SQLException {
		return roleStore.updateRoleDefinition(serverId, roleId, displayName, color, priority);
	}

	/** Counts Discord-linked accounts, channel links, role links, and role-parent relationships. */
	public synchronized BaselineStatistics statistics() throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT
					(SELECT COUNT(DISTINCT user_id) FROM user_links WHERE platform = 'discord') AS linked_accounts,
					(SELECT COUNT(*) FROM discord_channel_mappings) AS linked_channels,
					(SELECT COUNT(*) FROM discord_role_mappings) AS linked_roles,
					(SELECT COUNT(*) FROM role_parents) AS parent_roles
				""");
				ResultSet result = statement.executeQuery()) {
			result.next();
			return new BaselineStatistics(
					result.getLong("linked_accounts"),
					result.getLong("linked_channels"),
					result.getLong("linked_roles"),
					result.getLong("parent_roles"));
		}
	}

	/** Reports whether a role definition exists for the server and role IDs. */
	public synchronized boolean roleExists(String serverId, String roleId) throws SQLException {
		return roleStore.roleExists(serverId, roleId);
	}

	/** Reports whether an external identity is already linked to any user. */
	public synchronized boolean linkExists(String platform, String externalId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM user_links WHERE platform = ? AND external_id = ?")) {
			statement.setString(1, platform);
			statement.setString(2, externalId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Returns persisted central application settings. */
	public synchronized Map<String, String> applicationSettings() throws SQLException {
		Map<String, String> settings = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT setting_key, setting_value FROM application_settings");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				settings.put(result.getString("setting_key"), result.getString("setting_value"));
			}
		}
		return Map.copyOf(settings);
	}

	/** Persists central application settings atomically. */
	public synchronized void saveApplicationSettings(Map<String, String> settings) throws SQLException {
		inTransaction(() -> {
			try (PreparedStatement statement = connection.prepareStatement("""
					INSERT INTO application_settings (setting_key, setting_value) VALUES (?, ?)
					ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
					""")) {
				for (Map.Entry<String, String> setting : settings.entrySet()) {
					statement.setString(1, setting.getKey());
					statement.setString(2, setting.getValue());
					statement.addBatch();
				}
				statement.executeBatch();
			}
			return null;
		});
	}

	/** Executes a database operation atomically, rolling back if it fails. */
	<T> T inTransaction(SqlOperation<T> operation) throws SQLException {
		boolean previousAutoCommit = connection.getAutoCommit();
		connection.setAutoCommit(false);
		try {
			T value = operation.run();
			connection.commit();
			return value;
		} catch (SQLException | RuntimeException e) {
			connection.rollback();
			throw e;
		} finally {
			connection.setAutoCommit(previousAutoCommit);
		}
	}

	/** Executes a parameterized single-value existence query. */
	private boolean exists(String query, String value) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(query)) {
			statement.setString(1, value);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Database operation that may report a checked SQL failure. */
	@FunctionalInterface
	interface SqlOperation<T> {
		/**
		 * Runs one operation using the current database transaction.
		 *
		 * @return result produced by the operation
		 * @throws SQLException if the database operation fails
		 */
		T run() throws SQLException;
	}

	/** Closes the SQLite connection. */
	@Override
	public synchronized void close() throws SQLException {
		connection.close();
	}
}
