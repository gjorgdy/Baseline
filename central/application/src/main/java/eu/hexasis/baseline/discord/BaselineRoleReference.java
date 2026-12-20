package eu.hexasis.baseline.discord;

/** A server-scoped or global Baseline role identifier used by Discord commands and mappings. */
public record BaselineRoleReference(String serverId, String roleId) {
	public BaselineRoleReference {
		if (serverId != null && (serverId.isBlank() || serverId.contains("/"))) {
			throw new IllegalArgumentException("Role scope must be '*' or a server ID");
		}
		if (roleId == null || roleId.isBlank() || roleId.contains("/")) {
			throw new IllegalArgumentException("Role ID must not be blank or contain '/'");
		}
	}

	public static BaselineRoleReference parse(String value) {
		return parse(value, null);
	}

	public static BaselineRoleReference parse(String value, String globalServerId) {
		int separator = value == null ? -1 : value.indexOf('/');
		if (separator <= 0 || separator == value.length() - 1 || separator != value.lastIndexOf('/')) {
			throw new IllegalArgumentException("Role must use <server>/<role> or */<role> format");
		}
		String scope = value.substring(0, separator);
		return new BaselineRoleReference(scope.equals("*") || scope.equals(globalServerId)
				? null : scope, value.substring(separator + 1));
	}

	public static String format(String serverId, String roleId) {
		return (serverId == null ? "*" : serverId) + "/" + roleId;
	}

	public static String format(String serverId, String roleId, String globalServerId) {
		return (serverId == null ? globalServerId : serverId) + "/" + roleId;
	}
}