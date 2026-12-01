package eu.hexasis.baseline.central.objects;

import java.util.List;
import java.util.UUID;

/**
 * An account and its linked identities and assigned server roles.
 *
 * @param id unique account identifier
 * @param createdAt account creation time in epoch milliseconds
 * @param nickname optional account nickname
 * @param links linked external identities
 * @param roles assigned server roles
 */
public record Account(UUID id, long createdAt, String nickname, List<Link> links, List<UserRole> roles) {
	public Account {
		links = List.copyOf(links);
		roles = List.copyOf(roles);
	}

	/**
	 * Checks whether this account has the specified server-scoped role.
	 *
	 * @param serverId server that owns the role
	 * @param roleId server-scoped role identifier
	 * @return {@code true} if the role is assigned
	 */
	public boolean hasRole(String serverId, String roleId) {
		return roles.stream().anyMatch(role ->
				role.serverId().equals(serverId) && role.roleId().equals(roleId));
	}
}
