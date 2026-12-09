package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.Link;
import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.central.objects.UserRole;
import eu.hexasis.baseline.discord.AccountStore.ChannelMapping;
import eu.hexasis.baseline.discord.AccountStore.LinkResult;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class AccountStore implements AutoCloseable {
	private static final Set<PosixFilePermission> PRIVATE_DIRECTORY_PERMISSIONS =
			PosixFilePermissions.fromString("rwx------");
	private static final Set<PosixFilePermission> PRIVATE_FILE_PERMISSIONS =
			PosixFilePermissions.fromString("rw-------");
	private final Connection connection;

	/**
	 * Opens the SQLite database and ensures that its tables and indexes exist.
	 *
	 * @param databasePath SQLite file path
	 * @throws SQLException if the database cannot be initialized
	 */
	AccountStore(Path databasePath) throws SQLException {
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
		connection = DriverManager.getConnection("jdbc:sqlite:" + absolutePath);
		try {
			AccountDatabaseSchema.initialize(connection);
			restrictDatabaseFilePermissions(absolutePath);
		} catch (SQLException e) {
			connection.close();
			throw e;
		}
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
	synchronized UUID create(String nickname) throws SQLException {
		UUID id = UUID.randomUUID();
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO users(user_id, created_at, nickname) VALUES (?, ?, ?)")) {
			statement.setString(1, id.toString());
			statement.setLong(2, System.currentTimeMillis());
			statement.setString(3, nickname);
			statement.executeUpdate();
		}
		return id;
	}

	/** Finds one user row together with its links and roles. */
	synchronized Account find(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT creation_order, user_id, created_at, nickname FROM users WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? loadUser(result) : null;
			}
		}
	}

	/** Finds one user by a linked identity, including its roles and other links. */
	synchronized Account find(String platform, String externalId) throws SQLException {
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
	synchronized List<Account> list() throws SQLException {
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

	/** Moves links and roles to the oldest user and deletes the newer user atomically. */
	synchronized UUID merge(UUID firstId, UUID secondId) throws SQLException {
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
			try (PreparedStatement moveLinks = connection.prepareStatement(
					"UPDATE user_links SET user_id = ? WHERE user_id = ?");
					PreparedStatement moveRoles = connection.prepareStatement("""
							INSERT OR IGNORE INTO user_roles(user_id, server_id, role_id, granted_at)
							SELECT ?, server_id, role_id, granted_at FROM user_roles WHERE user_id = ?
							""");
					PreparedStatement deleteRoles = connection.prepareStatement(
							"DELETE FROM user_roles WHERE user_id = ?");
					PreparedStatement deleteUser = connection.prepareStatement(
							"DELETE FROM users WHERE user_id = ?")) {
				moveLinks.setString(1, oldest.id().toString());
				moveLinks.setString(2, newer.id().toString());
				moveLinks.executeUpdate();
				moveRoles.setString(1, oldest.id().toString());
				moveRoles.setString(2, newer.id().toString());
				moveRoles.executeUpdate();
				deleteRoles.setString(1, newer.id().toString());
				deleteRoles.executeUpdate();
				deleteUser.setString(1, newer.id().toString());
				deleteUser.executeUpdate();
			}
			return oldest.id();
		});
	}

	synchronized boolean unlinkDiscordChannel(String baselineChannel) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM discord_channel_mappings WHERE baseline_channel = ?")) {
			statement.setString(1, baselineChannel);
			return statement.executeUpdate() != 0;
		}
	}

	/** Inserts a linked external identity row. */
	synchronized void link(UUID userId, String platform, String externalId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO user_links(platform, external_id, user_id, linked_at)
				VALUES (?, ?, ?, ?)
				""")) {
			statement.setString(1, platform);
			statement.setString(2, externalId);
			statement.setString(3, userId.toString());
			statement.setLong(4, System.currentTimeMillis());
			statement.executeUpdate();
		}
	}

	/** Links both identities in one transaction, creating an account when neither is linked yet. */
	synchronized LinkResult linkDiscordToMinecraft(String discordId, String minecraftId) throws SQLException {
		return inTransaction(() -> {
			UUID discordAccount = accountIdForLink("discord", discordId);
			UUID minecraftAccount = accountIdForLink("minecraft", minecraftId);
			UUID accountId = discordAccount != null ? discordAccount : minecraftAccount;
			if (accountId == null) {
				accountId = UUID.randomUUID();
				try (PreparedStatement statement = connection.prepareStatement(
						"INSERT INTO users(user_id, created_at, nickname) VALUES (?, ?, NULL)")) {
					statement.setString(1, accountId.toString());
					statement.setLong(2, System.currentTimeMillis());
					statement.executeUpdate();
				}
			}
			if (discordAccount == null) {
				insertLink(accountId, "discord", discordId);
			}
			UUID replacedAccountId = null;
			if (minecraftAccount == null) {
				insertLink(accountId, "minecraft", minecraftId);
			} else if (!minecraftAccount.equals(accountId)) {
				try (PreparedStatement statement = connection.prepareStatement("""
						UPDATE user_links SET user_id = ?, linked_at = ?
						WHERE platform = 'minecraft' AND external_id = ?
						""")) {
					statement.setString(1, accountId.toString());
					statement.setLong(2, System.currentTimeMillis());
					statement.setString(3, minecraftId);
					if (statement.executeUpdate() != 1) {
						throw new SQLException("Minecraft link changed while linking Discord account");
					}
				}
				replacedAccountId = minecraftAccount;
			}
			return new LinkResult(accountId, replacedAccountId);
		});
	}

	synchronized boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM discord_role_mappings WHERE server_id IS ? AND role_id = ?")) {
			statement.setString(1, serverId);
			statement.setString(2, roleId);
			return statement.executeUpdate() != 0;
		}
	}

	synchronized boolean setRoleParent(
			String childServerId, String childRoleId, String parentServerId, String parentRoleId)
			throws SQLException {
		return inTransaction(() -> {
			if (!roleExists(childServerId, childRoleId) || !roleExists(parentServerId, parentRoleId)) {
				throw new IllegalArgumentException("Both parent and child roles must be defined");
			}
			if (roleParentWouldCreateCycle(childServerId, childRoleId, parentServerId, parentRoleId)) {
				throw new IllegalArgumentException("Parent roles cannot create a cycle");
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					SELECT 1 FROM role_parents
					WHERE child_server_id IS ? AND child_role_id = ?
						AND parent_server_id IS ? AND parent_role_id = ?
					""")) {
				statement.setString(1, childServerId);
				statement.setString(2, childRoleId);
				statement.setString(3, parentServerId);
				statement.setString(4, parentRoleId);
				try (ResultSet result = statement.executeQuery()) {
					if (result.next()) {
						return false;
					}
				}
			}
			try (PreparedStatement statement = connection.prepareStatement(
					"DELETE FROM role_parents WHERE child_server_id IS ? AND child_role_id = ?")) {
				statement.setString(1, childServerId);
				statement.setString(2, childRoleId);
				statement.executeUpdate();
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					INSERT INTO role_parents(child_server_id, child_role_id, parent_server_id, parent_role_id)
					VALUES (?, ?, ?, ?)
					""")) {
				statement.setString(1, childServerId);
				statement.setString(2, childRoleId);
				statement.setString(3, parentServerId);
				statement.setString(4, parentRoleId);
				statement.executeUpdate();
			}
			return true;
		});
	}

	private boolean roleParentWouldCreateCycle(
			String childServerId, String childRoleId, String parentServerId, String parentRoleId)
			throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE ancestors(server_id, role_id) AS (
					SELECT ?, ?
					UNION
					SELECT rp.parent_server_id, rp.parent_role_id
					FROM role_parents rp
					JOIN ancestors a ON rp.child_server_id IS a.server_id AND rp.child_role_id = a.role_id
				)
				SELECT 1 FROM ancestors WHERE server_id IS ? AND role_id = ?
				""")) {
			statement.setString(1, parentServerId);
			statement.setString(2, parentRoleId);
			statement.setString(3, childServerId);
			statement.setString(4, childRoleId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	synchronized boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM role_parents WHERE child_server_id IS ? AND child_role_id = ?")) {
			statement.setString(1, childServerId);
			statement.setString(2, childRoleId);
			return statement.executeUpdate() != 0;
		}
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

	synchronized boolean linkDiscordChannel(
			String baselineChannel, String discordChannelId, String webhookId, String webhookToken)
			throws SQLException {
		return inTransaction(() -> {
			boolean replaced;
			try (PreparedStatement statement = connection.prepareStatement("""
					SELECT 1 FROM discord_channel_mappings
					WHERE baseline_channel = ? OR discord_channel_id = ? OR webhook_id = ?
					LIMIT 1
					""")) {
				statement.setString(1, baselineChannel);
				statement.setString(2, discordChannelId);
				statement.setString(3, webhookId);
				try (ResultSet result = statement.executeQuery()) {
					replaced = result.next();
				}
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					DELETE FROM discord_channel_mappings
					WHERE baseline_channel = ? OR discord_channel_id = ? OR webhook_id = ?
					""")) {
				statement.setString(1, baselineChannel);
				statement.setString(2, discordChannelId);
				statement.setString(3, webhookId);
				statement.executeUpdate();
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					INSERT INTO discord_channel_mappings(
						baseline_channel, discord_channel_id, webhook_id, webhook_token) VALUES (?, ?, ?, ?)
					""")) {
				statement.setString(1, baselineChannel);
				statement.setString(2, discordChannelId);
				statement.setString(3, webhookId);
				statement.setString(4, webhookToken);
				statement.executeUpdate();
			}
			return replaced;
		});
	}

	synchronized boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException {
		return inTransaction(() -> {
			if (!roleExists(serverId, roleId)) {
				throw new IllegalArgumentException("Role is not registered: "
						+ (serverId == null ? "global" : serverId) + "/" + roleId);
			}
			boolean replaced;
			try (PreparedStatement statement = connection.prepareStatement("""
					SELECT 1 FROM discord_role_mappings
					WHERE (server_id IS ? AND role_id = ?) OR discord_role_id = ?
					LIMIT 1
					""")) {
				statement.setString(1, serverId);
				statement.setString(2, roleId);
				statement.setString(3, discordRoleId);
				try (ResultSet result = statement.executeQuery()) {
					replaced = result.next();
				}
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					DELETE FROM discord_role_mappings
					WHERE (server_id IS ? AND role_id = ?) OR discord_role_id = ?
					""")) {
				statement.setString(1, serverId);
				statement.setString(2, roleId);
				statement.setString(3, discordRoleId);
				statement.executeUpdate();
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					INSERT INTO discord_role_mappings(server_id, role_id, discord_role_id) VALUES (?, ?, ?)
					""")) {
				statement.setString(1, serverId);
				statement.setString(2, roleId);
				statement.setString(3, discordRoleId);
				statement.executeUpdate();
			}
			return replaced;
		});
	}

	synchronized Map<String, ChannelMapping> discordChannelMappings() throws SQLException {
		Map<String, ChannelMapping> mappings = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"""
				SELECT discord_channel_id, webhook_id, webhook_token, baseline_channel
				FROM discord_channel_mappings ORDER BY baseline_channel
				""");
			 ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				mappings.put(result.getString("baseline_channel"), new ChannelMapping(
						result.getString("discord_channel_id"),
						result.getString("webhook_id"),
						result.getString("webhook_token")));
			}
		}
		return Map.copyOf(mappings);
	}

	synchronized Map<String, String> discordRoleMappings() throws SQLException {
		Map<String, String> mappings = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"""
				SELECT CASE WHEN r.server_id IS NULL THEN '*'
					ELSE r.server_id END || '/' || r.role_id, m.discord_role_id
				FROM discord_role_mappings m JOIN roles r
					ON r.server_id IS m.server_id AND r.role_id = m.role_id
				""");
			 ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				mappings.put(result.getString(1), result.getString(2));
			}
		}
		return Map.copyOf(mappings);
	}

	/** Deletes one linked identity and reports whether a row was removed. */
	synchronized boolean unlink(UUID userId, String platform, String externalId) throws SQLException {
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
	synchronized boolean delete(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	/** Updates a user's nickname and reports whether the user row existed. */
	synchronized boolean setNickname(UUID userId, String nickname) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE users SET nickname = ? WHERE user_id = ?")) {
			statement.setString(1, nickname);
			statement.setString(2, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	/** Clears a user's nickname and reports whether the user row existed. */
	synchronized boolean clearNickname(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE users SET nickname = NULL WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	/** Inserts a registered server row with its authentication-token hash. */
	synchronized void registerServer(
			String serverId, String displayName, String profilePictureUrl, String authTokenHash)
			throws SQLException {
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
	}

	/** Returns a registered server's profile picture URL, or null when unset. */
	synchronized String serverProfilePictureUrl(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT profile_picture_url FROM servers WHERE server_id = ?")) {
			statement.setString(1, serverId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : null;
			}
		}
	}

	synchronized String serverDisplayName(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT display_name FROM servers WHERE server_id = ?")) {
			statement.setString(1, serverId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : null;
			}
		}
	}

	synchronized Map<String, String> serverDisplayNames() throws SQLException {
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

	synchronized Map<String, String> discordStatusChannels() throws SQLException {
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

	synchronized void setDiscordStatusChannel(String serverId, String discordChannelId) throws SQLException {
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

	synchronized void removeDiscordStatusChannel(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM discord_status_channels WHERE server_id = ?")) {
			statement.setString(1, serverId);
			statement.executeUpdate();
		}
	}

	synchronized boolean setServerProfilePictureUrl(String serverId, String profilePictureUrl)
			throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE servers SET profile_picture_url = ? WHERE server_id = ?")) {
			statement.setString(1, profilePictureUrl);
			statement.setString(2, serverId);
			return statement.executeUpdate() != 0;
		}
	}

	synchronized boolean setServerDisplayName(String serverId, String displayName) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE servers SET display_name = ? WHERE server_id = ?")) {
			statement.setString(1, displayName);
			statement.setString(2, serverId);
			return statement.executeUpdate() != 0;
		}
	}

	synchronized String serverAuthTokenHash(String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT auth_token_hash FROM servers WHERE server_id = ?")) {
			statement.setString(1, serverId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : null;
			}
		}
	}

	synchronized void setServerAuthTokenHash(String serverId, String tokenHash) throws SQLException {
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
	synchronized void registerRole(
			String serverId, String roleSlug, String displayName, String color, int priority) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO roles(server_id, role_id, display_name, color, priority, created_at)
				VALUES (?, ?, ?, ?, ?, ?)
				""")) {
			statement.setString(1, serverId);
			statement.setString(2, roleSlug);
			statement.setString(3, displayName);
			statement.setString(4, color);
			statement.setInt(5, priority);
			statement.setLong(6, System.currentTimeMillis());
			statement.executeUpdate();
		}
	}

	synchronized boolean synchronizeRoleDefinition(
			String serverId, String roleId, String displayName, String color) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				UPDATE roles SET display_name = ?, color = ?
				WHERE server_id IS ? AND role_id = ?
					AND (display_name != ? OR color IS NOT ?)
				""")) {
			statement.setString(1, displayName);
			statement.setString(2, color);
			statement.setString(3, serverId);
			statement.setString(4, roleId);
			statement.setString(5, displayName);
			statement.setString(6, color);
			return statement.executeUpdate() != 0;
		}
	}

	/** Inserts a role assignment. */
	synchronized void grantRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
					INSERT INTO user_roles(user_id, server_id, role_id, granted_at)
					SELECT ?, server_id, role_id, ? FROM roles WHERE server_id IS ? AND role_id = ?
					""")) {
			statement.setString(1, userId.toString());
			statement.setLong(2, System.currentTimeMillis());
			statement.setString(3, serverId);
			statement.setString(4, roleSlug);
			if (statement.executeUpdate() != 1) {
				throw new SQLException("The role definition disappeared while assigning it");
			}
		}
	}

	/** Removes a role assignment and reports whether it existed. */
	synchronized boolean revokeRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE descendants(server_id, role_id) AS (
					SELECT ?, ?
					UNION
					SELECT rp.child_server_id, rp.child_role_id
					FROM role_parents rp
					JOIN descendants d ON rp.parent_server_id IS d.server_id AND rp.parent_role_id = d.role_id
				)
				DELETE FROM user_roles
				WHERE user_id = ? AND EXISTS (
					SELECT 1 FROM descendants d
					WHERE d.server_id IS user_roles.server_id AND d.role_id = user_roles.role_id
				)
				""")) {
			statement.setString(1, serverId);
			statement.setString(2, roleSlug);
			statement.setString(3, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	/** Checks whether a user has the specified role directly or through a child role. */
	synchronized boolean hasRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE effective_roles(server_id, role_id) AS (
					SELECT server_id, role_id FROM user_roles WHERE user_id = ?
					UNION
					SELECT rp.parent_server_id, rp.parent_role_id
					FROM effective_roles er
					JOIN role_parents rp ON rp.child_server_id IS er.server_id AND rp.child_role_id = er.role_id
				)
				SELECT 1 FROM effective_roles WHERE server_id IS ? AND role_id = ?
				""")) {
			statement.setString(1, userId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleSlug);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Returns linked Minecraft identities with a global or server-specific whitelist assignment. */
	synchronized List<UUID> whitelistedMinecraftPlayers(String serverId) throws SQLException {
		List<UUID> players = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE effective_roles(user_id, server_id, role_id) AS (
					SELECT user_id, server_id, role_id FROM user_roles
					UNION
					SELECT er.user_id, rp.parent_server_id, rp.parent_role_id
					FROM effective_roles er
					JOIN role_parents rp ON rp.child_server_id IS er.server_id AND rp.child_role_id = er.role_id
				)
				SELECT DISTINCT l.external_id
				FROM user_links l
				JOIN effective_roles er ON er.user_id = l.user_id
				WHERE l.platform = 'minecraft' AND er.role_id = 'whitelist'
				AND (er.server_id IS NULL OR er.server_id = ?)
				ORDER BY l.external_id
				""")) {
			statement.setString(1, serverId);
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					players.add(UUID.fromString(result.getString(1)));
				}
			}
		}
		return List.copyOf(players);
	}

	/** Returns a linked Minecraft user's nickname or the provided fallback. */
	synchronized String nicknameForMinecraft(UUID playerId, String fallback) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT u.nickname
				FROM user_links l JOIN users u ON u.user_id = l.user_id
				WHERE l.platform = 'minecraft' AND l.external_id = ? AND u.nickname IS NOT NULL
				""")) {
			statement.setString(1, playerId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : fallback;
			}
		}
	}

	/** Loads the nicknames of all linked Minecraft identities. */
	synchronized Map<UUID, String> minecraftNicknames() throws SQLException {
		Map<UUID, String> nicknames = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT l.external_id, u.nickname
				FROM user_links l JOIN users u ON u.user_id = l.user_id
				WHERE l.platform = 'minecraft' AND u.nickname IS NOT NULL
				ORDER BY l.linked_at, l.external_id
				""");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				nicknames.put(UUID.fromString(result.getString(1)), result.getString(2));
			}
		}
		return Map.copyOf(nicknames);
	}

	/** Loads the highest-priority assigned role color for every linked Minecraft identity. */
	synchronized Map<UUID, String> minecraftRoleColors() throws SQLException {
		Map<UUID, String> roleColors = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE effective_roles(user_id, server_id, role_id) AS (
					SELECT user_id, server_id, role_id FROM user_roles
					UNION
					SELECT er.user_id, rp.parent_server_id, rp.parent_role_id
					FROM effective_roles er
					JOIN role_parents rp ON rp.child_server_id IS er.server_id AND rp.child_role_id = er.role_id
				)
					SELECT l.external_id, (
					SELECT r.color
					FROM effective_roles er
					JOIN roles r ON r.server_id IS er.server_id AND r.role_id = er.role_id
					WHERE er.user_id = l.user_id
					ORDER BY r.priority DESC, r.server_id, r.role_id
					LIMIT 1
				) AS role_color
				FROM user_links l
				WHERE l.platform = 'minecraft'
				ORDER BY l.linked_at, l.external_id
				""");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				String roleColor = result.getString("role_color");
				if (roleColor != null && !roleColor.equalsIgnoreCase("#FFFFFF")) {
					roleColors.put(UUID.fromString(result.getString("external_id")), roleColor);
				}
			}
		}
		return Map.copyOf(roleColors);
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
		List<UserRole> roles = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE effective_roles(server_id, role_id) AS (
					SELECT server_id, role_id FROM user_roles WHERE user_id = ?
					UNION
					SELECT rp.parent_server_id, rp.parent_role_id
					FROM effective_roles er
					JOIN role_parents rp ON rp.child_server_id IS er.server_id AND rp.child_role_id = er.role_id
				)
				SELECT r.server_id, r.role_id, r.display_name, r.color, r.priority,
					COALESCE(ur.granted_at, 0) AS granted_at
				FROM effective_roles er
				JOIN roles r ON r.server_id IS er.server_id AND r.role_id = er.role_id
				LEFT JOIN user_roles ur
					ON ur.user_id = ? AND ur.server_id IS er.server_id AND ur.role_id = er.role_id
				ORDER BY r.server_id, r.role_id
				""")) {
			statement.setString(1, id.toString());
			statement.setString(2, id.toString());
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					roles.add(new UserRole(rows.getString("server_id"), rows.getString("role_id"),
							rows.getString("display_name"), rows.getString("color"),
							rows.getInt("priority"), rows.getLong("granted_at")));
				}
			}
		}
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

	/** Reports whether a user row with the given UUID exists. */
	synchronized boolean userExists(UUID userId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM users WHERE user_id = ?")) {
			statement.setString(1, userId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Reports whether a server row with the given ID exists. */
	synchronized boolean serverExists(String serverId) throws SQLException {
		return exists("SELECT 1 FROM servers WHERE server_id = ?", serverId);
	}

	/** Lists all role definitions, including roles without assignments. */
	synchronized List<RoleDefinition> roleDefinitions() throws SQLException {
		List<RoleDefinition> roles = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT server_id, role_id FROM roles ORDER BY server_id, role_id");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				roles.add(new RoleDefinition(result.getString("server_id"), result.getString("role_id")));
			}
		}
		return List.copyOf(roles);
	}

	/** Lists each child role and its single inherited parent role. */
	synchronized Map<RoleDefinition, RoleDefinition> roleParents() throws SQLException {
		Map<RoleDefinition, RoleDefinition> parents = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT child_server_id, child_role_id, parent_server_id, parent_role_id
				FROM role_parents ORDER BY child_server_id, child_role_id
				""");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				RoleDefinition child = new RoleDefinition(
						result.getString("child_server_id"), result.getString("child_role_id"));
				RoleDefinition parent = new RoleDefinition(
						result.getString("parent_server_id"), result.getString("parent_role_id"));
				parents.put(child, parent);
			}
		}
		return Map.copyOf(parents);
	}

	/** Lists role definitions with their editable display metadata. */
	synchronized List<RoleDetails> roleDetails() throws SQLException {
		List<RoleDetails> roles = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT server_id, role_id, display_name, color, priority FROM roles ORDER BY server_id, role_id");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				roles.add(new RoleDetails(result.getString("server_id"), result.getString("role_id"),
						result.getString("display_name"), result.getString("color"), result.getInt("priority")));
			}
		}
		return List.copyOf(roles);
	}

	synchronized boolean updateRoleDefinition(
			String serverId, String roleId, String displayName, String color, int priority) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				UPDATE roles SET display_name = ?, color = ?, priority = ?
				WHERE server_id IS ? AND role_id = ?
					AND (display_name != ? OR color IS NOT ? OR priority != ?)
				""")) {
			statement.setString(1, displayName);
			statement.setString(2, color);
			statement.setInt(3, priority);
			statement.setString(4, serverId);
			statement.setString(5, roleId);
			statement.setString(6, displayName);
			statement.setString(7, color);
			statement.setInt(8, priority);
			return statement.executeUpdate() != 0;
		}
	}
	/** Counts Discord-linked accounts, channel links, role links, and role-parent relationships. */
	synchronized BaselineStatistics statistics() throws SQLException {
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
	synchronized boolean roleExists(String serverId, String roleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM roles WHERE server_id IS ? AND role_id = ?")) {
			statement.setString(1, serverId);
			statement.setString(2, roleId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Reports whether an external identity is already linked to any user. */
	synchronized boolean linkExists(String platform, String externalId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM user_links WHERE platform = ? AND external_id = ?")) {
			statement.setString(1, platform);
			statement.setString(2, externalId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	/** Executes a database operation atomically, rolling back if it fails. */
	private <T> T inTransaction(SqlOperation<T> operation) throws SQLException {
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

	@FunctionalInterface
	private interface SqlOperation<T> {
		/** Runs one operation on the current database transaction. */
		T run() throws SQLException;
	}

	/** Closes the SQLite connection. */
	@Override
	public synchronized void close() throws SQLException {
		connection.close();
	}
}
