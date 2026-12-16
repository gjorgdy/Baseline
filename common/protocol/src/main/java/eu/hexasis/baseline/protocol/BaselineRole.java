package eu.hexasis.baseline.protocol;

/** An effective Baseline role identifier and its server scope, or {@code null} scope for a global role. */
public record BaselineRole(String serverId, String roleId) {
}