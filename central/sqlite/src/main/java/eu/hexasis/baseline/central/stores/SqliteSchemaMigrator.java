package eu.hexasis.baseline.central.stores;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

final class SqliteSchemaMigrator {
	private static final int CURRENT_VERSION = 3;

	private SqliteSchemaMigrator() {
	}

	static void migrate(Connection connection) throws SQLException {
		int version = userVersion(connection);
		if (version > CURRENT_VERSION) {
			throw new SQLException("Database schema version " + version
					+ " is newer than the supported version " + CURRENT_VERSION);
		}
		while (version < CURRENT_VERSION) {
			int nextVersion = version + 1;
			boolean originalAutoCommit = connection.getAutoCommit();
			if (nextVersion == 3) {
				setForeignKeys(connection, false);
			}
			connection.setAutoCommit(false);
			try {
				switch (nextVersion) {
					case 1 -> AccountDatabaseSchema.createVersionOneSchema(connection);
					case 2 -> migrateIdentityAndServerPlatforms(connection);
					case 3 -> migrateScopedKeysAndSessionConstraints(connection);
					default -> throw new SQLException("No SQLite migration is defined for version " + nextVersion);
				}
				if (nextVersion == 3) {
					verifyForeignKeys(connection);
				}
				setUserVersion(connection, nextVersion);
				connection.commit();
			} catch (SQLException | RuntimeException failure) {
				connection.rollback();
				throw failure;
			} finally {
				connection.setAutoCommit(originalAutoCommit);
				if (nextVersion == 3) {
					setForeignKeys(connection, true);
				}
			}
			version = nextVersion;
		}
	}

	private static int userVersion(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("PRAGMA user_version")) {
			return result.next() ? result.getInt(1) : 0;
		}
	}

	private static void setUserVersion(Connection connection, int version) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("PRAGMA user_version = " + version);
		}
	}

	private static void setForeignKeys(Connection connection, boolean enabled) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("PRAGMA foreign_keys = " + (enabled ? "ON" : "OFF"));
		}
	}

	private static void migrateIdentityAndServerPlatforms(Connection connection) throws SQLException {
		removeIdentityPlatformConstraint(connection);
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
			statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS user_links_by_user_platform "
					+ "ON user_links(user_id, platform)");
			statement.execute("DROP INDEX IF EXISTS user_links_by_user");
		}
		ensureServerPlatformColumn(connection);
	}

	private static void removeIdentityPlatformConstraint(Connection connection) throws SQLException {
		String tableSql;
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery(
						"SELECT sql FROM sqlite_master WHERE type = 'table' AND name = 'user_links'")) {
			tableSql = result.next() ? result.getString("sql") : null;
		}
		if (tableSql == null || !tableSql.toUpperCase(Locale.ROOT).contains("CHECK (PLATFORM IN (")) {
			return;
		}
		try (Statement statement = connection.createStatement()) {
			statement.execute("DROP INDEX IF EXISTS user_links_by_user");
			statement.execute("DROP INDEX IF EXISTS user_links_by_user_platform");
			statement.execute("""
					CREATE TABLE user_links_replacement (
						platform TEXT NOT NULL,
						external_id TEXT NOT NULL,
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						linked_at INTEGER NOT NULL,
						PRIMARY KEY (platform, external_id)
					)
					""");
			statement.execute("""
					INSERT INTO user_links_replacement(platform, external_id, user_id, linked_at)
					SELECT platform, external_id, user_id, linked_at FROM user_links
					""");
			statement.execute("DROP TABLE user_links");
			statement.execute("ALTER TABLE user_links_replacement RENAME TO user_links");
		}
	}

	private static void ensureServerPlatformColumn(Connection connection) throws SQLException {
		boolean platformColumnExists = false;
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("PRAGMA table_info(servers)")) {
			while (result.next()) {
				if ("platform".equals(result.getString("name"))) {
					platformColumnExists = true;
					break;
				}
			}
		}
		try (Statement statement = connection.createStatement()) {
			if (!platformColumnExists) {
				statement.execute("ALTER TABLE servers ADD COLUMN platform TEXT "
						+ "CHECK (platform IS NULL OR platform IN ('minecraft', 'hytale'))");
			}
			statement.execute("UPDATE servers SET platform = 'minecraft' WHERE platform IS NULL");
		}
	}

	private static void migrateScopedKeysAndSessionConstraints(Connection connection) throws SQLException {
		createReplacementScopeTables(connection);
		copyScopeRows(connection);
		replaceScopeTables(connection);
		createScopeIndexes(connection);
		replacePlayerSessions(connection);
	}

	private static void createReplacementScopeTables(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("""
					CREATE TABLE roles_v3 (
						role_key INTEGER PRIMARY KEY AUTOINCREMENT,
						server_id TEXT REFERENCES servers(server_id) ON DELETE CASCADE,
						role_id TEXT NOT NULL,
						display_name TEXT NOT NULL,
						color TEXT,
						priority INTEGER NOT NULL DEFAULT 0,
						created_at INTEGER NOT NULL,
						UNIQUE(role_key, server_id, role_id),
						CHECK (color IS NULL OR (length(color) = 7 AND substr(color, 1, 1) = '#'
							AND substr(color, 2) NOT GLOB '*[^0-9a-fA-F]*'))
					)
					""");
			statement.execute("""
					CREATE TABLE channels_v3 (
						channel_key INTEGER PRIMARY KEY AUTOINCREMENT,
						server_id TEXT REFERENCES servers(server_id) ON DELETE CASCADE,
						channel_id TEXT NOT NULL,
						display_name TEXT NOT NULL,
						UNIQUE(channel_key, server_id, channel_id)
					)
					""");
			statement.execute("""
					CREATE TABLE user_roles_v3 (
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						role_key INTEGER NOT NULL REFERENCES roles_v3(role_key) ON DELETE CASCADE,
						server_id TEXT,
						role_id TEXT NOT NULL,
						granted_at INTEGER NOT NULL,
						PRIMARY KEY(user_id, server_id, role_id),
						FOREIGN KEY(role_key, server_id, role_id)
							REFERENCES roles_v3(role_key, server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("CREATE UNIQUE INDEX user_global_roles_by_user_v3 "
					+ "ON user_roles_v3(user_id, role_id) WHERE server_id IS NULL");
			statement.execute("""
					CREATE TABLE role_parents_v3 (
						child_role_key INTEGER NOT NULL UNIQUE REFERENCES roles_v3(role_key) ON DELETE CASCADE,
						parent_role_key INTEGER NOT NULL REFERENCES roles_v3(role_key) ON DELETE CASCADE,
						child_server_id TEXT,
						child_role_id TEXT NOT NULL,
						parent_server_id TEXT,
						parent_role_id TEXT NOT NULL,
						FOREIGN KEY(child_role_key, child_server_id, child_role_id)
							REFERENCES roles_v3(role_key, server_id, role_id) ON DELETE CASCADE,
						FOREIGN KEY(parent_role_key, parent_server_id, parent_role_id)
							REFERENCES roles_v3(role_key, server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE TABLE discord_role_mappings_v3 (
						role_key INTEGER NOT NULL UNIQUE REFERENCES roles_v3(role_key) ON DELETE CASCADE,
						server_id TEXT,
						role_id TEXT NOT NULL,
						discord_role_id TEXT NOT NULL UNIQUE,
						FOREIGN KEY(role_key, server_id, role_id)
							REFERENCES roles_v3(role_key, server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE TABLE discord_channel_mappings_v3 (
						channel_key INTEGER NOT NULL UNIQUE REFERENCES channels_v3(channel_key) ON DELETE CASCADE,
						server_id TEXT,
						channel_id TEXT NOT NULL,
						discord_channel_id TEXT NOT NULL UNIQUE,
						webhook_id TEXT UNIQUE,
						webhook_token TEXT,
						FOREIGN KEY(channel_key, server_id, channel_id)
							REFERENCES channels_v3(channel_key, server_id, channel_id) ON DELETE CASCADE
					)
					""");
		}
	}

	private static void copyScopeRows(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("""
					INSERT INTO roles_v3(server_id, role_id, display_name, color, priority, created_at)
					SELECT server_id, role_id, display_name, color, priority, created_at FROM roles
					WHERE server_id IS NULL OR EXISTS (SELECT 1 FROM servers WHERE servers.server_id = roles.server_id)
					""");
			statement.execute("""
					INSERT INTO channels_v3(server_id, channel_id, display_name)
					SELECT server_id, channel_id, display_name FROM channels
					WHERE server_id IS NULL OR EXISTS (SELECT 1 FROM servers WHERE servers.server_id = channels.server_id)
					""");
			statement.execute("""
					INSERT OR IGNORE INTO user_roles_v3(user_id, role_key, server_id, role_id, granted_at)
					SELECT ur.user_id, r.role_key, r.server_id, r.role_id, ur.granted_at
					FROM user_roles ur
					JOIN users u ON u.user_id = ur.user_id
					JOIN roles_v3 r ON r.server_id IS ur.server_id AND r.role_id = ur.role_id
					ORDER BY ur.granted_at DESC, ur.rowid DESC
					""");
			statement.execute("""
					INSERT OR IGNORE INTO role_parents_v3(
						child_role_key, parent_role_key, child_server_id, child_role_id, parent_server_id, parent_role_id)
					SELECT child.role_key, parent.role_key, child.server_id, child.role_id,
						parent.server_id, parent.role_id
					FROM role_parents rp
					JOIN roles_v3 child ON child.server_id IS rp.child_server_id AND child.role_id = rp.child_role_id
					JOIN roles_v3 parent ON parent.server_id IS rp.parent_server_id AND parent.role_id = rp.parent_role_id
					ORDER BY rp.rowid
					""");
			statement.execute("""
					INSERT OR IGNORE INTO discord_role_mappings_v3(role_key, server_id, role_id, discord_role_id)
					SELECT roles.role_key, roles.server_id, roles.role_id, mappings.discord_role_id
					FROM discord_role_mappings mappings
					JOIN roles_v3 roles ON roles.server_id IS mappings.server_id AND roles.role_id = mappings.role_id
					ORDER BY mappings.rowid
					""");
			statement.execute("""
					INSERT OR IGNORE INTO discord_channel_mappings_v3(
						channel_key, server_id, channel_id, discord_channel_id, webhook_id, webhook_token)
					SELECT channels.channel_key, channels.server_id, channels.channel_id,
						mappings.discord_channel_id, mappings.webhook_id, mappings.webhook_token
					FROM discord_channel_mappings mappings
					JOIN channels_v3 channels
						ON channels.server_id IS mappings.server_id AND channels.channel_id = mappings.channel_id
					ORDER BY mappings.rowid
					""");
		}
	}

	private static void replaceScopeTables(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("DROP INDEX user_global_roles_by_user_v3");
			statement.execute("DROP TABLE user_roles");
			statement.execute("DROP TABLE role_parents");
			statement.execute("DROP TABLE discord_role_mappings");
			statement.execute("DROP TABLE discord_channel_mappings");
			statement.execute("DROP TABLE roles");
			statement.execute("DROP TABLE channels");
			statement.execute("ALTER TABLE roles_v3 RENAME TO roles");
			statement.execute("ALTER TABLE channels_v3 RENAME TO channels");
			statement.execute("ALTER TABLE user_roles_v3 RENAME TO user_roles");
			statement.execute("ALTER TABLE role_parents_v3 RENAME TO role_parents");
			statement.execute("ALTER TABLE discord_role_mappings_v3 RENAME TO discord_role_mappings");
			statement.execute("ALTER TABLE discord_channel_mappings_v3 RENAME TO discord_channel_mappings");
		}
	}

	private static void createScopeIndexes(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("CREATE UNIQUE INDEX global_roles_by_id ON roles(role_id) WHERE server_id IS NULL");
			statement.execute("CREATE UNIQUE INDEX roles_by_server_and_id "
					+ "ON roles(server_id, role_id) WHERE server_id IS NOT NULL");
			statement.execute("CREATE UNIQUE INDEX global_channels_by_id "
					+ "ON channels(channel_id) WHERE server_id IS NULL");
			statement.execute("CREATE UNIQUE INDEX channels_by_server_and_id "
					+ "ON channels(server_id, channel_id) WHERE server_id IS NOT NULL");
			statement.execute("CREATE INDEX user_roles_by_role_key ON user_roles(role_key)");
			statement.execute("CREATE INDEX user_roles_by_scope ON user_roles(server_id, role_id)");
			statement.execute("CREATE UNIQUE INDEX user_global_roles_by_user "
					+ "ON user_roles(user_id, role_id) WHERE server_id IS NULL");
			statement.execute("CREATE INDEX role_parents_by_child_scope "
					+ "ON role_parents(child_server_id, child_role_id)");
			statement.execute("CREATE INDEX role_parents_by_parent_scope "
					+ "ON role_parents(parent_server_id, parent_role_id)");
			statement.execute("CREATE INDEX role_parents_by_parent_key ON role_parents(parent_role_key)");
			statement.execute("CREATE INDEX discord_role_mappings_by_scope "
					+ "ON discord_role_mappings(server_id, role_id)");
			statement.execute("CREATE INDEX discord_channel_mappings_by_scope "
					+ "ON discord_channel_mappings(server_id, channel_id)");
		}
	}

	private static void replacePlayerSessions(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("""
					UPDATE player_sessions SET
						last_seen_at = MAX(started_at, last_seen_at),
						ended_at = CASE WHEN ended_at IS NULL THEN NULL
							ELSE MAX(started_at, last_seen_at, ended_at) END
					""");
			statement.execute("""
					CREATE TABLE player_sessions_v3 (
						session_id INTEGER PRIMARY KEY AUTOINCREMENT,
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						server_id TEXT NOT NULL,
						started_at INTEGER NOT NULL,
						last_seen_at INTEGER NOT NULL,
						ip_address TEXT,
						ended_at INTEGER,
						CHECK (last_seen_at >= started_at),
						CHECK (ended_at IS NULL OR ended_at >= last_seen_at)
					)
					""");
			statement.execute("""
					INSERT INTO player_sessions_v3(session_id, user_id, server_id, started_at,
						last_seen_at, ip_address, ended_at)
					SELECT sessions.session_id, sessions.user_id, sessions.server_id, sessions.started_at,
						sessions.last_seen_at, sessions.ip_address, sessions.ended_at
					FROM player_sessions sessions
					JOIN users ON users.user_id = sessions.user_id
					ORDER BY sessions.session_id
					""");
			statement.execute("DROP TABLE player_sessions");
			statement.execute("ALTER TABLE player_sessions_v3 RENAME TO player_sessions");
			statement.execute("CREATE INDEX player_sessions_by_user_time "
					+ "ON player_sessions(user_id, started_at DESC)");
			statement.execute("CREATE INDEX player_sessions_by_server_time "
					+ "ON player_sessions(server_id, started_at DESC)");
			statement.execute("CREATE INDEX player_sessions_by_ip ON player_sessions(ip_address)");
			statement.execute("""
					CREATE TRIGGER remove_unused_ip_geolocation
					AFTER DELETE ON player_sessions
					WHEN OLD.ip_address IS NOT NULL
					BEGIN
						DELETE FROM ip_geolocations
						WHERE ip_address = OLD.ip_address
						AND NOT EXISTS (SELECT 1 FROM player_sessions WHERE ip_address = OLD.ip_address);
					END
					""");
			statement.execute("DELETE FROM ip_geolocations WHERE NOT EXISTS "
					+ "(SELECT 1 FROM player_sessions WHERE player_sessions.ip_address = ip_geolocations.ip_address)");
		}
	}

	private static void verifyForeignKeys(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("PRAGMA foreign_key_check")) {
			if (result.next()) {
				throw new SQLException("SQLite migration left an invalid foreign key in table "
						+ result.getString("table"));
			}
		}
	}
}