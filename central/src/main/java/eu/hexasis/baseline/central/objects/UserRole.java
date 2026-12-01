package eu.hexasis.baseline.central.objects;

/**
 * A role assigned to an account.
 *
 * @param serverId server that owns the role
 * @param roleId server-scoped role identifier
 * @param displayName human-readable role name
 * @param color optional hexadecimal display color
 * @param grantedAt assignment time in epoch milliseconds
 */
public record UserRole(String serverId, String roleId, String displayName, String color, long grantedAt) {
}
