package eu.hexasis.baseline.central.objects;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * An account and its linked identities and assigned roles.
 *
 * @param id unique account identifier
 * @param createdAt account creation time in epoch milliseconds
 * @param nickname optional account nickname
 * @param links linked external identities
 * @param roles assigned server-specific and global roles
 */
public record Account(UUID id, long createdAt, String nickname, List<Link> links, List<UserRole> roles) {
	public Account {
		links = List.copyOf(links);
		roles = List.copyOf(roles);
	}

	/**
	 * Checks whether this account has the specified role in a server scope.
	 * Global roles are effective in every server scope.
	 *
	 * @param serverId server scope, or {@code null} to check only global roles
	 * @param roleId role identifier
	 * @return {@code true} if the role is assigned
	 */
	public boolean hasRole(String serverId, String roleId) {
		return roles.stream().anyMatch(role ->
				(role.serverId() == null || Objects.equals(role.serverId(), serverId))
						&& role.roleId().equals(roleId));
	}
}
