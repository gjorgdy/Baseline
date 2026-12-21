package eu.hexasis.baseline.central.stores;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SqliteAccountRepositoryTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-SQL-001")
	void deletingGlobalDefinitionsCascadesToDependentRecordsAndKeepsGlobalScope() throws Exception {
		try (SqliteAccountRepository repository = new SqliteAccountRepository(
				temporaryDirectory.resolve("global-dependencies.sqlite"))) {
			UUID userId = repository.create("Player");
			RoleStore roles = new RoleStore(repository);
			roles.registerRole(null, "global-parent", "Global Parent", null, 0);
			roles.registerRole(null, "global-child", "Global Child", null, 0);
			roles.grantRole(userId, null, "global-parent");
			roles.setRoleParent(null, "global-child", null, "global-parent");
			roles.linkDiscordRole(null, "global-parent", "discord-role");

			ChannelStore channels = new ChannelStore(repository);
			channels.create(null, "global-chat", "Global Chat");
			channels.linkDiscordChannel(null, "global-chat", "discord-channel", "webhook", "secret");
			repository.saveApplicationSettings(Map.of("central_server_id", "renamed-central"));

			try (var statement = repository.connection().createStatement()) {
				statement.executeUpdate("DELETE FROM roles WHERE server_id IS NULL AND role_id = 'global-parent'");
				statement.executeUpdate("DELETE FROM channels WHERE server_id IS NULL AND channel_id = 'global-chat'");
			}

			assertEquals(0, count(repository, "SELECT COUNT(*) FROM user_roles WHERE role_id = 'global-parent'"));
			assertEquals(0, count(repository, "SELECT COUNT(*) FROM role_parents WHERE parent_role_id = 'global-parent'"));
			assertEquals(0, count(repository,
					"SELECT COUNT(*) FROM discord_role_mappings WHERE role_id = 'global-parent'"));
			assertEquals(0, count(repository,
					"SELECT COUNT(*) FROM discord_channel_mappings WHERE channel_id = 'global-chat'"));
			assertEquals(1, count(repository,
					"SELECT COUNT(*) FROM roles WHERE server_id IS NULL AND role_id = 'global-child'"));
			assertEquals("renamed-central", repository.applicationSettings().get("central_server_id"));
			assertTrue(foreignKeyCheckIsClean(repository));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SQL-002")
	void playerSessionTimestampsCannotMoveBackwards() throws Exception {
		try (SqliteAccountRepository repository = new SqliteAccountRepository(
				temporaryDirectory.resolve("session-constraints.sqlite"))) {
			UUID userId = repository.create("Player");
			assertThrows(SQLException.class, () -> insertSession(repository, userId,
					"survival", 200, 199, null));
			assertThrows(SQLException.class, () -> insertSession(repository, userId,
					"survival", 200, 250, 240L));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SQL-003")
	void deletingRegisteredServerPurgesSessionsAndCurrentOrHistoricalRelaySources() throws Exception {
		try (SqliteAccountRepository repository = new SqliteAccountRepository(
				temporaryDirectory.resolve("server-history.sqlite"))) {
			repository.registerServer("survival", "Survival", null, "token-hash", "general", "General");
			repository.registerServer("creative", "Creative", null, "token-hash", "general", "General");
			UUID userId = repository.create("Player");
			insertSession(repository, userId, "survival", 100, 150, 150L);
			repository.recordChatRelayVolume("survival", "Minecraft", 1_000, 1, 0);
			repository.recordChatRelayVolume("survival-image-share", "Minecraft", 1_000, 2, 0);
			repository.recordChatRelayVolume("creative", "Minecraft", 1_000, 3, 0);
			repository.recordChatRelayVolume("central", "Minecraft", 1_000, 4, 0);

			assertFalse(repository.deleteServer("central"));
			assertTrue(repository.deleteServer("survival"));

			assertEquals(0, count(repository, "SELECT COUNT(*) FROM player_sessions WHERE server_id = 'survival'"));
			assertEquals(2, repository.chatRelayVolume(0, 10_000, null).size());
			assertTrue(repository.chatRelayVolume(0, 10_000, null).stream()
					.noneMatch(volume -> volume.serverId().startsWith("survival")));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SQL-005")
	void deletingServerPreservesMetricsOwnedByLegacyServerUsingReservedImageShareId() throws Exception {
		try (SqliteAccountRepository repository = new SqliteAccountRepository(
				temporaryDirectory.resolve("legacy-image-share-owner.sqlite"))) {
			repository.registerServer("survival", "Survival", null, "token-hash", "general", "General");
			try (var statement = repository.connection().createStatement()) {
				statement.executeUpdate("INSERT INTO servers(server_id, display_name, created_at) "
						+ "VALUES ('survival-image-share', 'Legacy Image Share', 1)");
			}
			repository.recordChatRelayVolume("survival-image-share", "Minecraft", 1_000, 5, 0);

			assertTrue(repository.deleteServer("survival"));

			var remainingVolume = repository.chatRelayVolume(0, 10_000, null);
			assertEquals(1, remainingVolume.size());
			assertEquals("survival-image-share", remainingVolume.getFirst().serverId());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SQL-004")
	void versionZeroDatabaseUpgradesIdentityServerAndSessionSchemasAndDropsRedundantIndex() throws Exception {
		Path databasePath = temporaryDirectory.resolve("legacy.sqlite");
		UUID userId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
		long startedAt = System.currentTimeMillis() - 2_000;
		long lastSeenAt = startedAt + 1_000;
		try (var connection = DriverManager.getConnection("jdbc:sqlite:" + databasePath);
				var statement = connection.createStatement()) {
			statement.execute("PRAGMA foreign_keys = ON");
			statement.execute("""
					CREATE TABLE users (
						creation_order INTEGER PRIMARY KEY AUTOINCREMENT,
						user_id TEXT NOT NULL UNIQUE,
						created_at INTEGER NOT NULL,
						nickname TEXT
					)
					""");
			statement.execute("""
					CREATE TABLE user_links (
						platform TEXT NOT NULL CHECK (platform IN ('discord', 'minecraft')),
						external_id TEXT NOT NULL,
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						linked_at INTEGER NOT NULL,
						PRIMARY KEY (platform, external_id)
					)
					""");
			statement.execute("""
					CREATE TABLE servers (
						server_id TEXT PRIMARY KEY NOT NULL,
						display_name TEXT NOT NULL,
						profile_picture_url TEXT,
						auth_token_hash TEXT,
						created_at INTEGER NOT NULL
					)
					""");
			statement.execute("""
					CREATE TABLE player_sessions (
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
			statement.execute("""
					CREATE TABLE roles (
						server_id TEXT REFERENCES servers(server_id) ON DELETE CASCADE,
						role_id TEXT NOT NULL,
						display_name TEXT NOT NULL,
						color TEXT,
						priority INTEGER NOT NULL DEFAULT 0,
						created_at INTEGER NOT NULL,
						PRIMARY KEY (server_id, role_id)
					)
					""");
			statement.execute("""
					CREATE TABLE user_roles (
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						server_id TEXT,
						role_id TEXT NOT NULL,
						granted_at INTEGER NOT NULL,
						PRIMARY KEY (user_id, server_id, role_id),
						FOREIGN KEY (server_id, role_id) REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE TABLE role_parents (
						child_server_id TEXT,
						child_role_id TEXT NOT NULL,
						parent_server_id TEXT,
						parent_role_id TEXT NOT NULL,
						PRIMARY KEY (child_server_id, child_role_id),
						FOREIGN KEY (child_server_id, child_role_id) REFERENCES roles(server_id, role_id) ON DELETE CASCADE,
						FOREIGN KEY (parent_server_id, parent_role_id) REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE TABLE discord_role_mappings (
						server_id TEXT,
						role_id TEXT NOT NULL,
						discord_role_id TEXT NOT NULL UNIQUE,
						PRIMARY KEY (server_id, role_id),
						FOREIGN KEY (server_id, role_id) REFERENCES roles(server_id, role_id) ON DELETE CASCADE
					)
					""");
			statement.execute("""
					CREATE TABLE channels (
						server_id TEXT REFERENCES servers(server_id) ON DELETE CASCADE,
						channel_id TEXT NOT NULL,
						display_name TEXT NOT NULL,
						UNIQUE(server_id, channel_id)
					)
					""");
			statement.execute("""
					CREATE TABLE discord_channel_mappings (
						server_id TEXT,
						channel_id TEXT NOT NULL,
						discord_channel_id TEXT NOT NULL UNIQUE,
						webhook_id TEXT UNIQUE,
						webhook_token TEXT,
						UNIQUE(server_id, channel_id),
						FOREIGN KEY (server_id, channel_id) REFERENCES channels(server_id, channel_id) ON DELETE CASCADE
					)
					""");
			statement.executeUpdate("INSERT INTO users(user_id, created_at, nickname) VALUES ('"
					+ userId + "', 1, 'Player')");
			statement.executeUpdate("INSERT INTO user_links VALUES ('minecraft', 'old-id', '"
					+ userId + "', 10)");
			statement.executeUpdate("INSERT INTO user_links VALUES ('minecraft', 'new-id', '"
					+ userId + "', 20)");
			statement.executeUpdate("INSERT INTO servers VALUES ('legacy', 'Legacy', NULL, 'hash', 1)");
			statement.executeUpdate("INSERT INTO roles VALUES (NULL, 'legacy-global', 'Legacy Global', NULL, 0, 1)");
			statement.executeUpdate("INSERT INTO roles VALUES (NULL, 'legacy-child', 'Legacy Child', NULL, 0, 1)");
			statement.executeUpdate("INSERT INTO user_roles VALUES ('" + userId + "', NULL, 'legacy-global', 1)");
			statement.executeUpdate("INSERT INTO role_parents VALUES (NULL, 'legacy-child', NULL, 'legacy-global')");
			statement.executeUpdate("INSERT INTO discord_role_mappings VALUES (NULL, 'legacy-global', 'discord-role')");
			statement.executeUpdate("INSERT INTO channels VALUES (NULL, 'legacy-general', 'Legacy General')");
			statement.executeUpdate("INSERT INTO discord_channel_mappings "
					+ "VALUES (NULL, 'legacy-general', 'discord-channel', NULL, NULL)");
			statement.executeUpdate("INSERT INTO player_sessions(user_id, server_id, started_at, last_seen_at, ended_at) "
					+ "VALUES ('" + userId + "', 'legacy', " + startedAt + ", " + lastSeenAt + ", "
					+ (startedAt + 500) + ")");
			statement.execute("PRAGMA user_version = 0");
		}

		try (SqliteAccountRepository repository = new SqliteAccountRepository(databasePath)) {
			assertEquals(3, pragmaValue(repository, "user_version"));
			assertEquals(1, count(repository, "SELECT COUNT(*) FROM user_links WHERE external_id = 'new-id'"));
			assertEquals(0, count(repository, "SELECT COUNT(*) FROM user_links WHERE external_id = 'old-id'"));
			try (var statement = repository.connection().createStatement();
					var result = statement.executeQuery("SELECT platform FROM servers WHERE server_id = 'legacy'")) {
				assertTrue(result.next());
				assertEquals("minecraft", result.getString(1));
			}
			try (var statement = repository.connection().createStatement();
					var result = statement.executeQuery("SELECT last_seen_at, ended_at FROM player_sessions")) {
				assertTrue(result.next());
				assertEquals(lastSeenAt, result.getLong("last_seen_at"));
				assertEquals(lastSeenAt, result.getLong("ended_at"));
			}
			try (var statement = repository.connection().createStatement()) {
				statement.executeUpdate("INSERT INTO user_links(platform, external_id, user_id, linked_at) "
						+ "VALUES ('hytale', 'hytale-id', '" + userId + "', 30)");
			}
			assertTrue(userLookupUsesPlatformIndex(repository));
			assertEquals(0, count(repository,
					"SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'user_links_by_user'"));
			assertEquals(0, count(repository,
					"SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' "
							+ "AND name = 'user_global_roles_by_user_v3'"));
			try (var statement = repository.connection().createStatement()) {
				statement.executeUpdate("DELETE FROM roles WHERE server_id IS NULL AND role_id = 'legacy-global'");
				statement.executeUpdate("DELETE FROM channels WHERE server_id IS NULL AND channel_id = 'legacy-general'");
			}
			assertEquals(0, count(repository, "SELECT COUNT(*) FROM user_roles WHERE role_id = 'legacy-global'"));
			assertEquals(0, count(repository, "SELECT COUNT(*) FROM role_parents WHERE parent_role_id = 'legacy-global'"));
			assertEquals(0, count(repository,
					"SELECT COUNT(*) FROM discord_role_mappings WHERE role_id = 'legacy-global'"));
			assertEquals(0, count(repository,
					"SELECT COUNT(*) FROM discord_channel_mappings WHERE channel_id = 'legacy-general'"));
			assertTrue(foreignKeyCheckIsClean(repository));
		}
	}

	private static void insertSession(
			SqliteAccountRepository repository, UUID userId, String serverId,
			long startedAt, long lastSeenAt, Long endedAt) throws SQLException {
		try (var statement = repository.connection().prepareStatement("""
				INSERT INTO player_sessions(user_id, server_id, started_at, last_seen_at, ended_at)
				VALUES (?, ?, ?, ?, ?)
				""")) {
			statement.setString(1, userId.toString());
			statement.setString(2, serverId);
			statement.setLong(3, startedAt);
			statement.setLong(4, lastSeenAt);
			if (endedAt == null) {
				statement.setNull(5, java.sql.Types.BIGINT);
			} else {
				statement.setLong(5, endedAt);
			}
			statement.executeUpdate();
		}
	}

	private static long count(SqliteAccountRepository repository, String query) throws SQLException {
		try (var statement = repository.connection().createStatement(); var result = statement.executeQuery(query)) {
			return result.getLong(1);
		}
	}

	private static long pragmaValue(SqliteAccountRepository repository, String pragma) throws SQLException {
		try (var statement = repository.connection().createStatement();
				var result = statement.executeQuery("PRAGMA " + pragma)) {
			return result.getLong(1);
		}
	}

	private static boolean userLookupUsesPlatformIndex(SqliteAccountRepository repository) throws SQLException {
		try (var statement = repository.connection().createStatement();
				var result = statement.executeQuery("EXPLAIN QUERY PLAN "
						+ "SELECT * FROM user_links WHERE user_id = '123e4567-e89b-12d3-a456-426614174000'")) {
			while (result.next()) {
				if (result.getString("detail").contains("user_links_by_user_platform")) {
					return true;
				}
			}
			return false;
		}
	}

	private static boolean foreignKeyCheckIsClean(SqliteAccountRepository repository) throws SQLException {
		try (var statement = repository.connection().createStatement();
				var result = statement.executeQuery("PRAGMA foreign_key_check")) {
			return !result.next();
		}
	}
}