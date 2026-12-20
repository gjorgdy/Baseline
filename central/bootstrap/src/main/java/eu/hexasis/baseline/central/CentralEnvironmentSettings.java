package eu.hexasis.baseline.central;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Central Server settings explicitly supplied through environment variables. */
record CentralEnvironmentSettings(String serverName, String serverId, String websocketPath,
		Set<String> configuredVariables) {
	static final String SERVER_NAME = "CENTRAL_SERVER_NAME";
	static final String SERVER_ID = "CENTRAL_SERVER_ID";
	static final String WEBSOCKET_PATH = "WEBSOCKET_PATH";
	private static final Set<String> CENTRAL_VARIABLES = Set.of(SERVER_NAME, SERVER_ID, WEBSOCKET_PATH);

	CentralEnvironmentSettings {
		if (configuredVariables == null) {
			throw new IllegalArgumentException("Configured Central Server variables are required");
		}
		configuredVariables = Set.copyOf(configuredVariables);
	}

	static CentralEnvironmentSettings fromEnvironment(Map<String, String> environment) {
		if (environment == null) {
			throw new IllegalArgumentException("Central Server environment values are required");
		}
		Set<String> configuredVariables = environment.keySet().stream()
				.filter(CENTRAL_VARIABLES::contains)
				.collect(Collectors.toUnmodifiableSet());
		return new CentralEnvironmentSettings(environment.get(SERVER_NAME), environment.get(SERVER_ID),
				environment.get(WEBSOCKET_PATH), configuredVariables);
	}

	static CentralEnvironmentSettings empty() {
		return new CentralEnvironmentSettings(null, null, null, Set.of());
	}

	CentralSettings applyTo(CentralSettings storedSettings) {
		if (storedSettings == null) {
			throw new IllegalArgumentException("Stored Central Server settings are required");
		}
		return new CentralSettings(storedSettings.discordConfiguration(),
				isConfigured(WEBSOCKET_PATH) ? websocketPath : storedSettings.websocketPath(),
				isConfigured(SERVER_NAME) ? serverName : storedSettings.serverName(),
				isConfigured(SERVER_ID) ? serverId : storedSettings.serverId());
	}

	boolean isConfigured(String variable) {
		return configuredVariables.contains(variable);
	}
}