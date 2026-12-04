package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.Link;
import eu.hexasis.baseline.central.objects.UserRole;
import eu.hexasis.baseline.discord.DiscordAccountStore.DiscordChannelMapping;
import eu.hexasis.baseline.discord.DiscordAccountStore.DiscordLinkResult;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class AccountStore implements AutoCloseable {
	private final Connection connection;

	/**
	 * Opens the SQLite database and ensures that its tables and indexes exist.
	 *
	 * @param databasePath SQLite file path
	 * @throws SQLException if the database cannot be initialized
	 */
	AccountStore(java.nio.file.Path databasePath) throws SQLException {
		java.nio.file.Path absolutePath = databasePath.toAbsolutePath().normalize();
		java.nio.file.Path parent = absolutePath.getParent();
		try {
			if (parent != null) {
				java.nio.file.Files.createDirectories(parent);
			}
		} catch (java.io.IOException e) {
			throw new SQLException("Could not create database directory " + parent, e);
		}
		connection = DriverManager.getConnection("jdbc:sqlite:" + absolutePath);
		try (Statement statement = connection.createStatement()) {
			statement.execute("PRAGMA foreign_keys = ON");
			statement.execute("PRAGMA busy_timeout = 5000");
			statement.execute("PRAGMA journal_mode = WAL");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS users (
						creation_order INTEGER PRIMARY KEY AUTOINCREMENT,
						user_id TEXT NOT NULL UNIQUE,
						created_at INTEGER NOT NULL,
						nickname TEXT
					)
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS user_links (
						platform TEXT NOT NULL CHECK (platform IN ('minecraft', 'discord')),
						external_id TEXT NOT NULL,
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						linked_at INTEGER NOT NULL,
						PRIMARY KEY (platform, external_id)
					)
					""");
			statement.execute("CREATE INDEX IF NOT EXISTS user_links_by_user ON user_links(user_id)");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS servers (
						server_id TEXT PRIMARY KEY NOT NULL,
						display_name TEXT NOT NULL,
						profile_picture_url TEXT,
						auth_token_hash TEXT,
						created_at INTEGER NOT NULL
					)
					""");
			ensureColumn(statement, "servers", "profile_picture_url", "TEXT");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS roles (
						server_id TEXT NOT NULL REFERENCES servers(server_id) ON DELETE CASCADE,
						role_id TEXT NOT NULL,
						display_name TEXT NOT NULL,
						color TEXT,
						priority INTEGER NOT NULL DEFAULT 0,
						created_at INTEGER NOT NULL,
						PRIMARY KEY (server_id, role_id),
						CHECK (color IS NULL OR (
							length(color) = 7 AND substr(color, 1, 1) = '#'
							AND substr(color, 2) NOT GLOB '*[^0-9a-fA-F]*'
						))
					)
					""");
			ensureColumn(statement, "roles", "priority", "INTEGER NOT NULL DEFAULT 0");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS user_roles (
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						server_id TEXT NOT NULL,
						role_id TEXT NOT NULL,
						granted_at INTEGER NOT NULL,
						PRIMARY KEY (user_id, server_id, role_id),
						FOREIGN KEY (server_id, role_id) REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("CREATE INDEX IF NOT EXISTS user_roles_by_role ON user_roles(server_id, role_id)");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS discord_channel_mappings (
						baseline_channel TEXT PRIMARY KEY NOT NULL,
						discord_channel_id TEXT NOT NULL UNIQUE,
						webhook_id TEXT UNIQUE,
						webhook_token TEXT
					)
					""");
			ensureColumn(statement, "discord_channel_mappings", "webhook_id", "TEXT");
			ensureColumn(statement, "discord_channel_mappings", "webhook_token", "TEXT");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS discord_role_mappings (
						server_id TEXT NOT NULL,
						role_id TEXT NOT NULL,
						discord_role_id TEXT NOT NULL UNIQUE,
						PRIMARY KEY (server_id, role_id),
						FOREIGN KEY (server_id, role_id) REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS discord_status_channels (
						server_id TEXT PRIMARY KEY NOT NULL REFERENCES servers(server_id) ON DELETE CASCADE,
						discord_channel_id TEXT NOT NULL UNIQUE
					)
					""");
		} catch (SQLException e) {
			connection.close();
			throw e;
		}
	}

	private static void ensureColumn(Statement statement, String table, String column, String definition)
			throws SQLException {
		boolean present = false;
		try (ResultSet columns = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
			while (columns.next()) {
				if (columns.getString("name").equals(column)) {
					present = true;
					break;
				}
			}
		}
		if (!present) {
			statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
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
	synchronized DiscordLinkResult linkDiscordToMinecraft(String discordId, String minecraftId) throws SQLException {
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
			return new DiscordLinkResult(accountId, replacedAccountId);
		});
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
			boolean replaced;
			try (PreparedStatement statement = connection.prepareStatement("""
					SELECT 1 FROM discord_role_mappings
					WHERE (server_id = ? AND role_id = ?) OR discord_role_id = ?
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
					WHERE (server_id = ? AND role_id = ?) OR discord_role_id = ?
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

	synchronized Map<String, DiscordChannelMapping> discordChannelMappings() throws SQLException {
		Map<String, DiscordChannelMapping> mappings = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"""
				SELECT discord_channel_id, webhook_id, webhook_token, baseline_channel
				FROM discord_channel_mappings ORDER BY baseline_channel
				""");
			 ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				mappings.put(result.getString("baseline_channel"), new DiscordChannelMapping(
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
				"SELECT server_id || ':' || role_id, discord_role_id FROM discord_role_mappings");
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

	/** Inserts a registered server row. */
	synchronized void registerServer(String serverId, String displayName, String profilePictureUrl)
			throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO servers(server_id, display_name, profile_picture_url, created_at)
				VALUES (?, ?, ?, ?)
				""")) {
			statement.setString(1, serverId);
			statement.setString(2, displayName);
			statement.setString(3, profilePictureUrl);
			statement.setLong(4, System.currentTimeMillis());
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

	/** Inserts a role definition for a server. */
	synchronized void registerRole(
			String serverId, String roleSlug, String displayName, String color, int priority) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO roles(role_id, server_id, display_name, color, priority, created_at)
				VALUES (?, ?, ?, ?, ?, ?)
				""")) {
			statement.setString(1, roleSlug);
			statement.setString(2, serverId);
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
				WHERE server_id = ? AND role_id = ?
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
				INSERT INTO user_roles(user_id, server_id, role_id, granted_at) VALUES (?, ?, ?, ?)
				""")) {
			statement.setString(1, userId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleSlug);
			statement.setLong(4, System.currentTimeMillis());
			statement.executeUpdate();
		}
	}

	/** Removes a role assignment and reports whether it existed. */
	synchronized boolean revokeRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM user_roles WHERE user_id = ? AND server_id = ? AND role_id = ?")) {
			statement.setString(1, userId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleSlug);
			return statement.executeUpdate() != 0;
		}
	}

	/** Checks whether a user has the specified server-scoped role assignment. */
	synchronized boolean hasRole(UUID userId, String serverId, String roleSlug) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM user_roles WHERE user_id = ? AND server_id = ? AND role_id = ?")) {
			statement.setString(1, userId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleSlug);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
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
				SELECT l.external_id, (
					SELECT r.color
					FROM user_roles ur
					JOIN roles r ON r.server_id = ur.server_id AND r.role_id = ur.role_id
					WHERE ur.user_id = l.user_id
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
				SELECT r.server_id, r.role_id, r.display_name, r.color, r.priority, ur.granted_at
				FROM user_roles ur
				JOIN roles r ON r.server_id = ur.server_id AND r.role_id = ur.role_id
				WHERE ur.user_id = ? ORDER BY r.server_id, r.role_id
				""")) {
			statement.setString(1, id.toString());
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

	/** Reports whether a role definition exists for the server and role IDs. */
	synchronized boolean roleExists(String serverId, String roleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM roles WHERE server_id = ? AND role_id = ?")) {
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
