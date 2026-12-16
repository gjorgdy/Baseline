package eu.hexasis.baseline.central.objects;

/**
 * A role assigned to an account.
 *
 * @param serverId server that owns the role, or {@code null} for a global role
 * @param roleId role identifier within its scope
 * @param displayName human-readable role name
 * @param color optional hexadecimal display color
 * @param priority role precedence, with higher values taking precedence
 * @param grantedAt assignment time in epoch milliseconds
 */
public record UserRole(
		String serverId, String roleId, String displayName, String color, int priority, long grantedAt) {
}
