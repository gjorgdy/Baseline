package eu.hexasis.baseline.central;

/** Converts the Central Server namespace for global scopes to and from persisted null scopes. */
final class CentralServerScope {
	private CentralServerScope() {
	}

	static String toStoredScope(String scope, String centralServerId) {
		return scope == null || scope.equals("*") || scope.equals(centralServerId) ? null : scope;
	}

	static String fromStoredScope(String scope, String centralServerId) {
		return scope == null ? centralServerId : scope;
	}
}