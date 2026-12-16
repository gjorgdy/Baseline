package eu.hexasis.baseline.central.objects;

/** Editable metadata for a defined Baseline role. */
public record RoleDetails(String serverId, String roleId, String displayName, String color, int priority) {
}