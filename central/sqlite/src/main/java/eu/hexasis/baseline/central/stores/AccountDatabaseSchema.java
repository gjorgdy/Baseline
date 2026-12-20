package eu.hexasis.baseline.central.stores;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

final class AccountDatabaseSchema {
	private AccountDatabaseSchema() {
	}

	static void initialize(Connection connection) throws SQLException {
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
						platform TEXT NOT NULL CHECK (platform IN ('minecraft', 'hytale', 'discord')),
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
						platform TEXT CHECK (platform IS NULL OR platform IN ('minecraft', 'hytale')),
						auth_token_hash TEXT,
						created_at INTEGER NOT NULL
					)
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS roles (
						server_id TEXT REFERENCES servers(server_id) ON DELETE CASCADE,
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
			statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS global_roles_by_id ON roles(role_id) WHERE server_id IS NULL");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS user_roles (
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						server_id TEXT,
						role_id TEXT NOT NULL,
						granted_at INTEGER NOT NULL,
						PRIMARY KEY (user_id, server_id, role_id),
						FOREIGN KEY (server_id, role_id)
							REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE UNIQUE INDEX IF NOT EXISTS user_global_roles_by_user
					ON user_roles(user_id, role_id) WHERE server_id IS NULL
					""");
			statement.execute("CREATE INDEX IF NOT EXISTS user_roles_by_role ON user_roles(server_id, role_id)");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS role_parents (
						child_server_id TEXT,
						child_role_id TEXT NOT NULL,
						parent_server_id TEXT,
						parent_role_id TEXT NOT NULL,
						PRIMARY KEY (child_server_id, child_role_id),
						FOREIGN KEY (child_server_id, child_role_id)
							REFERENCES roles(server_id, role_id) ON DELETE CASCADE,
						FOREIGN KEY (parent_server_id, parent_role_id)
							REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE UNIQUE INDEX IF NOT EXISTS global_role_parents_by_child
					ON role_parents(child_role_id) WHERE child_server_id IS NULL
					""");
			statement.execute("""
					CREATE INDEX IF NOT EXISTS role_parents_by_parent
					ON role_parents(parent_server_id, parent_role_id)
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS channels (
						server_id TEXT REFERENCES servers(server_id) ON DELETE CASCADE,
						channel_id TEXT NOT NULL,
						display_name TEXT NOT NULL,
						UNIQUE(server_id, channel_id)
					)
					""");
			statement.execute("""
					CREATE UNIQUE INDEX IF NOT EXISTS global_channels_by_id
					ON channels(channel_id) WHERE server_id IS NULL
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS discord_channel_mappings (
						server_id TEXT,
						channel_id TEXT NOT NULL,
						discord_channel_id TEXT NOT NULL UNIQUE,
						webhook_id TEXT UNIQUE,
						webhook_token TEXT,
						UNIQUE(server_id, channel_id),
						FOREIGN KEY (server_id, channel_id)
							REFERENCES channels(server_id, channel_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE UNIQUE INDEX IF NOT EXISTS discord_global_channels_by_id
					ON discord_channel_mappings(channel_id) WHERE server_id IS NULL
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS discord_role_mappings (
						server_id TEXT,
						role_id TEXT NOT NULL,
						discord_role_id TEXT NOT NULL UNIQUE,
						PRIMARY KEY (server_id, role_id),
						FOREIGN KEY (server_id, role_id)
							REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE UNIQUE INDEX IF NOT EXISTS discord_global_roles_by_id
					ON discord_role_mappings(role_id) WHERE server_id IS NULL
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS discord_status_channels (
						server_id TEXT PRIMARY KEY NOT NULL REFERENCES servers(server_id) ON DELETE CASCADE,
						discord_channel_id TEXT NOT NULL UNIQUE
					)
				""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS admin_action_audit (
						audit_id INTEGER PRIMARY KEY AUTOINCREMENT,
						occurred_at INTEGER NOT NULL,
						action TEXT NOT NULL,
						target TEXT NOT NULL,
						outcome TEXT NOT NULL CHECK (outcome IN ('success', 'failure')),
						operator_identity TEXT,
						source_address TEXT
					)
					""");
			statement.execute("CREATE INDEX IF NOT EXISTS admin_action_audit_by_time "
					+ "ON admin_action_audit(occurred_at DESC, audit_id DESC)");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS player_sessions (
						session_id INTEGER PRIMARY KEY AUTOINCREMENT,
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						server_id TEXT NOT NULL,
						started_at INTEGER NOT NULL,
						last_seen_at INTEGER NOT NULL,
						ip_address TEXT,
						ended_at INTEGER,
						CHECK (ended_at IS NULL OR ended_at >= started_at)
					)
					""");
			statement.execute("CREATE INDEX IF NOT EXISTS player_sessions_by_user_time "
					+ "ON player_sessions(user_id, started_at DESC)");
			statement.execute("CREATE INDEX IF NOT EXISTS player_sessions_by_server_time "
					+ "ON player_sessions(server_id, started_at DESC)");
			statement.execute("CREATE INDEX IF NOT EXISTS player_sessions_by_ip "
					+ "ON player_sessions(ip_address)");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS ip_geolocations (
						ip_address TEXT PRIMARY KEY NOT NULL,
						city TEXT NOT NULL,
						region TEXT NOT NULL,
						country TEXT NOT NULL,
						country_code TEXT NOT NULL,
						latitude REAL NOT NULL CHECK (latitude BETWEEN -90 AND 90),
						longitude REAL NOT NULL CHECK (longitude BETWEEN -180 AND 180),
						updated_at INTEGER NOT NULL
					)
					""");
			statement.execute("""
					CREATE TRIGGER IF NOT EXISTS remove_unused_ip_geolocation
					AFTER DELETE ON player_sessions
					WHEN OLD.ip_address IS NOT NULL
					BEGIN
						DELETE FROM ip_geolocations
						WHERE ip_address = OLD.ip_address
						AND NOT EXISTS (SELECT 1 FROM player_sessions WHERE ip_address = OLD.ip_address);
					END
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS relay_volume_minutely (
						minute_start INTEGER NOT NULL,
						server_id TEXT NOT NULL,
						platform TEXT NOT NULL,
						message_count INTEGER NOT NULL DEFAULT 0,
						fanout_failures INTEGER NOT NULL DEFAULT 0,
						PRIMARY KEY (minute_start, server_id, platform)
					)
					""");
			statement.execute("CREATE INDEX IF NOT EXISTS relay_volume_by_server_time "
					+ "ON relay_volume_minutely(server_id, minute_start DESC)");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS application_settings (
						setting_key TEXT PRIMARY KEY NOT NULL,
						setting_value TEXT NOT NULL
					)
					""");
		}
		migrateHytaleLinkPlatform(connection);
		migrateSinglePlatformLinks(connection);
		migrateServerPlatform(connection);
	}

	private static void migrateSinglePlatformLinks(Connection connection) throws SQLException {
		boolean originalAutoCommit = connection.getAutoCommit();
		connection.setAutoCommit(false);
		try (Statement statement = connection.createStatement()) {
			statement.execute("""
					DELETE FROM user_links
					WHERE rowid <> (
						SELECT candidate.rowid FROM user_links candidate
						WHERE candidate.user_id = user_links.user_id
						AND candidate.platform = user_links.platform
						ORDER BY candidate.linked_at DESC, candidate.rowid DESC
						LIMIT 1
					)
					""");
			statement.execute("""
					CREATE UNIQUE INDEX IF NOT EXISTS user_links_by_user_platform
					ON user_links(user_id, platform)
					""");
			connection.commit();
		} catch (SQLException failure) {
			connection.rollback();
			throw failure;
		} finally {
			connection.setAutoCommit(originalAutoCommit);
		}
	}

	private static void migrateServerPlatform(Connection connection) throws SQLException {
		boolean platformColumnExists = false;
		try (Statement statement = connection.createStatement();
				var result = statement.executeQuery("PRAGMA table_info(servers)")) {
			while (result.next()) {
				if ("platform".equals(result.getString("name"))) {
					platformColumnExists = true;
					break;
				}
			}
		}
		if (!platformColumnExists) {
			try (Statement statement = connection.createStatement()) {
				statement.execute("ALTER TABLE servers ADD COLUMN platform TEXT "
						+ "CHECK (platform IS NULL OR platform IN ('minecraft', 'hytale'))");
				statement.execute("UPDATE servers SET platform = 'minecraft' WHERE platform IS NULL");
			}
		}
	}

	private static void migrateHytaleLinkPlatform(Connection connection) throws SQLException {
		String tableSql;
		try (Statement statement = connection.createStatement();
				var result = statement.executeQuery(
						"SELECT sql FROM sqlite_master WHERE type = 'table' AND name = 'user_links'")) {
			tableSql = result.next() ? result.getString("sql") : null;
		}
		if (tableSql == null || tableSql.contains("'hytale'")) {
			return;
		}

		boolean originalAutoCommit = connection.getAutoCommit();
		try (Statement statement = connection.createStatement()) {
			statement.execute("PRAGMA foreign_keys = OFF");
			connection.setAutoCommit(false);
			statement.execute("ALTER TABLE user_links RENAME TO user_links_before_hytale");
			statement.execute("""
					CREATE TABLE user_links (
						platform TEXT NOT NULL CHECK (platform IN ('minecraft', 'hytale', 'discord')),
						external_id TEXT NOT NULL,
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						linked_at INTEGER NOT NULL,
						PRIMARY KEY (platform, external_id)
					)
					""");
			statement.execute("""
					INSERT INTO user_links(platform, external_id, user_id, linked_at)
					SELECT platform, external_id, user_id, linked_at FROM user_links_before_hytale
					""");
			statement.execute("DROP TABLE user_links_before_hytale");
			statement.execute("CREATE INDEX IF NOT EXISTS user_links_by_user ON user_links(user_id)");
			connection.commit();
		} catch (SQLException e) {
			connection.rollback();
			throw e;
		} finally {
			connection.setAutoCommit(originalAutoCommit);
			try (Statement statement = connection.createStatement()) {
				statement.execute("PRAGMA foreign_keys = ON");
			}
		}
	}
}