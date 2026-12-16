package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.central.objects.UserRole;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class RoleStore {
	private final SqliteAccountRepository database;
	private final Connection connection;

	RoleStore(SqliteAccountRepository database) {
		this.database = database;
		connection = database.connection();
	}

	boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException {
		return database.inTransaction(() -> {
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

	boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM discord_role_mappings WHERE server_id IS ? AND role_id = ?")) {
			statement.setString(1, serverId);
			statement.setString(2, roleId);
			return statement.executeUpdate() != 0;
		}
	}

	Map<String, String> discordRoleMappings() throws SQLException {
		Map<String, String> mappings = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement("""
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

	boolean setRoleParent(String childServerId, String childRoleId,
			String parentServerId, String parentRoleId) throws SQLException {
		return database.inTransaction(() -> {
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

	boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM role_parents WHERE child_server_id IS ? AND child_role_id = ?")) {
			statement.setString(1, childServerId);
			statement.setString(2, childRoleId);
			return statement.executeUpdate() != 0;
		}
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

	void registerRole(String serverId, String roleId, String displayName, String color, int priority)
			throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO roles(server_id, role_id, display_name, color, priority, created_at)
				VALUES (?, ?, ?, ?, ?, ?)
				""")) {
			statement.setString(1, serverId);
			statement.setString(2, roleId);
			statement.setString(3, displayName);
			statement.setString(4, color);
			statement.setInt(5, priority);
			statement.setLong(6, System.currentTimeMillis());
			statement.executeUpdate();
		}
	}

	boolean deleteRole(String serverId, String roleId) throws SQLException {
		return database.inTransaction(() -> {
			try (PreparedStatement assignments = connection.prepareStatement(
					"DELETE FROM user_roles WHERE server_id IS ? AND role_id = ?");
					PreparedStatement parents = connection.prepareStatement("""
							DELETE FROM role_parents
							WHERE (child_server_id IS ? AND child_role_id = ?)
								OR (parent_server_id IS ? AND parent_role_id = ?)
							""");
					PreparedStatement mappings = connection.prepareStatement(
							"DELETE FROM discord_role_mappings WHERE server_id IS ? AND role_id = ?");
					PreparedStatement definition = connection.prepareStatement(
							"DELETE FROM roles WHERE server_id IS ? AND role_id = ?")) {
				assignments.setString(1, serverId);
				assignments.setString(2, roleId);
				assignments.executeUpdate();
				parents.setString(1, serverId);
				parents.setString(2, roleId);
				parents.setString(3, serverId);
				parents.setString(4, roleId);
				parents.executeUpdate();
				mappings.setString(1, serverId);
				mappings.setString(2, roleId);
				mappings.executeUpdate();
				definition.setString(1, serverId);
				definition.setString(2, roleId);
				return definition.executeUpdate() != 0;
			}
		});
	}

	boolean synchronizeRoleDefinition(String serverId, String roleId, String displayName, String color)
			throws SQLException {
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

	boolean updateRoleDefinition(String serverId, String roleId, String displayName,
			String color, int priority) throws SQLException {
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

	void grantRole(UUID userId, String serverId, String roleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO user_roles(user_id, server_id, role_id, granted_at)
				SELECT ?, server_id, role_id, ? FROM roles WHERE server_id IS ? AND role_id = ?
				""")) {
			statement.setString(1, userId.toString());
			statement.setLong(2, System.currentTimeMillis());
			statement.setString(3, serverId);
			statement.setString(4, roleId);
			if (statement.executeUpdate() != 1) {
				throw new SQLException("The role definition disappeared while assigning it");
			}
		}
	}

	boolean revokeRole(UUID userId, String serverId, String roleId) throws SQLException {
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
			statement.setString(2, roleId);
			statement.setString(3, userId.toString());
			return statement.executeUpdate() != 0;
		}
	}

	boolean revokeWhitelistAssignments(UUID userId, String serverId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE whitelist_sources(assigned_server_id, assigned_role_id,
						effective_server_id, effective_role_id) AS (
					SELECT server_id, role_id, server_id, role_id
					FROM user_roles WHERE user_id = ?
					UNION
					SELECT source.assigned_server_id, source.assigned_role_id,
						parent.parent_server_id, parent.parent_role_id
					FROM whitelist_sources source
					JOIN role_parents parent
						ON parent.child_server_id IS source.effective_server_id
						AND parent.child_role_id = source.effective_role_id
				)
				DELETE FROM user_roles
				WHERE user_id = ? AND EXISTS (
					SELECT 1 FROM whitelist_sources source
					WHERE source.assigned_server_id IS user_roles.server_id
						AND source.assigned_role_id = user_roles.role_id
						AND source.effective_role_id = 'whitelist'
						AND (source.effective_server_id IS NULL OR source.effective_server_id = ?)
				)
				""")) {
			statement.setString(1, userId.toString());
			statement.setString(2, userId.toString());
			statement.setString(3, serverId);
			return statement.executeUpdate() != 0;
		}
	}

	boolean hasRole(UUID userId, String serverId, String roleId) throws SQLException {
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
			statement.setString(3, roleId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	List<UUID> whitelistedPlayers(
			String platform, String serverId, String roleId, boolean globalOnly) throws SQLException {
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
				WHERE l.platform = ? AND er.role_id = ?
				AND (er.server_id IS NULL OR (? = 0 AND er.server_id = ?))
				ORDER BY l.external_id
				""")) {
			statement.setString(1, platform);
			statement.setString(2, roleId);
			statement.setInt(3, globalOnly ? 1 : 0);
			statement.setString(4, serverId);
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					players.add(UUID.fromString(result.getString(1)));
				}
			}
		}
		return List.copyOf(players);
	}

	boolean isWhitelistedPlayer(
			UUID playerId, String platform, String serverId, String roleId, boolean globalOnly) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				WITH RECURSIVE effective_roles(user_id, server_id, role_id) AS (
					SELECT user_id, server_id, role_id FROM user_roles
					UNION
					SELECT er.user_id, rp.parent_server_id, rp.parent_role_id
					FROM effective_roles er
					JOIN role_parents rp ON rp.child_server_id IS er.server_id AND rp.child_role_id = er.role_id
				)
				SELECT 1
				FROM user_links l
				JOIN effective_roles er ON er.user_id = l.user_id
				WHERE l.platform = ? AND l.external_id = ? AND er.role_id = ?
					AND (er.server_id IS NULL OR (? = 0 AND er.server_id = ?))
				LIMIT 1
				""")) {
			statement.setString(1, platform);
			statement.setString(2, playerId.toString());
			statement.setString(3, roleId);
			statement.setInt(4, globalOnly ? 1 : 0);
			statement.setString(5, serverId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	Map<UUID, String> roleColors(String platform) throws SQLException {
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
				WHERE l.platform = ?
				ORDER BY l.linked_at, l.external_id
				""")) {
			statement.setString(1, platform);
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					String roleColor = result.getString("role_color");
					if (roleColor != null && !roleColor.equalsIgnoreCase("#FFFFFF")) {
						roleColors.put(UUID.fromString(result.getString("external_id")), roleColor);
					}
				}
			}
		}
		return Map.copyOf(roleColors);
	}

	List<UserRole> rolesForUser(UUID userId) throws SQLException {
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
			statement.setString(1, userId.toString());
			statement.setString(2, userId.toString());
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					roles.add(new UserRole(result.getString("server_id"), result.getString("role_id"),
							result.getString("display_name"), result.getString("color"),
							result.getInt("priority"), result.getLong("granted_at")));
				}
			}
		}
		return roles;
	}

	List<RoleDefinition> roleDefinitions() throws SQLException {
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

	Map<RoleDefinition, RoleDefinition> roleParents() throws SQLException {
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

	List<RoleDetails> roleDetails() throws SQLException {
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

	boolean roleExists(String serverId, String roleId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM roles WHERE server_id IS ? AND role_id = ?")) {
			statement.setString(1, serverId);
			statement.setString(2, roleId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}
}