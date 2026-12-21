package eu.hexasis.baseline.central;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Central Server settings explicitly supplied through environment variables. */
record CentralEnvironmentSettings(String serverName, String serverId, String websocketPath,
		Integer webAdminPort, Integer websocketPort, String webAdminLogo, Set<String> configuredVariables) {
	static final String SERVER_NAME = "CENTRAL_SERVER_NAME";
	static final String SERVER_ID = "CENTRAL_SERVER_ID";
	static final String WEBSOCKET_PATH = "WEBSOCKET_PATH";
	static final String WEB_ADMIN_PORT = "WEB_ADMIN_PORT";
	static final String WEBSOCKET_PORT = "WEBSOCKET_PORT";
	static final String WEB_ADMIN_LOGO = "WEB_ADMIN_LOGO";
	private static final Set<String> CENTRAL_VARIABLES = Set.of(SERVER_NAME, SERVER_ID, WEBSOCKET_PATH,
			WEB_ADMIN_PORT, WEBSOCKET_PORT, WEB_ADMIN_LOGO);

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
		Integer webAdminPort = configuredVariables.contains(WEB_ADMIN_PORT)
				? CentralSettings.parsePort(environment.get(WEB_ADMIN_PORT), "WEB_ADMIN_PORT") : null;
		Integer websocketPort = configuredVariables.contains(WEBSOCKET_PORT)
				? CentralSettings.parsePort(environment.get(WEBSOCKET_PORT), "WEBSOCKET_PORT") : null;
		return new CentralEnvironmentSettings(environment.get(SERVER_NAME), environment.get(SERVER_ID),
				environment.get(WEBSOCKET_PATH), webAdminPort, websocketPort, environment.get(WEB_ADMIN_LOGO),
				configuredVariables);
	}

	static CentralEnvironmentSettings empty() {
		return new CentralEnvironmentSettings(null, null, null, null, null, null, Set.of());
	}

	CentralEnvironmentSettings withListenerPortOverrides(Integer webAdminPortOverride, Integer websocketPortOverride) {
		if (webAdminPortOverride == null && websocketPortOverride == null) {
			return this;
		}
		Set<String> updatedVariables = new HashSet<>(configuredVariables);
		if (webAdminPortOverride != null) {
			CentralSettings.validatePort(webAdminPortOverride, "--admin-port");
			updatedVariables.add(WEB_ADMIN_PORT);
		}
		if (websocketPortOverride != null) {
			CentralSettings.validatePort(websocketPortOverride, "--port");
			updatedVariables.add(WEBSOCKET_PORT);
		}
		return new CentralEnvironmentSettings(serverName, serverId, websocketPath,
				webAdminPortOverride == null ? webAdminPort : webAdminPortOverride,
				websocketPortOverride == null ? websocketPort : websocketPortOverride,
				webAdminLogo, updatedVariables);
	}

	CentralSettings applyTo(CentralSettings storedSettings) {
		if (storedSettings == null) {
			throw new IllegalArgumentException("Stored Central Server settings are required");
		}
		return new CentralSettings(storedSettings.discordConfiguration(),
				isConfigured(WEBSOCKET_PATH) ? websocketPath : storedSettings.websocketPath(),
				isConfigured(WEB_ADMIN_PORT) ? webAdminPort : storedSettings.webAdminPort(),
				isConfigured(WEBSOCKET_PORT) ? websocketPort : storedSettings.websocketPort(),
				isConfigured(WEB_ADMIN_LOGO) ? webAdminLogo : storedSettings.webAdminLogo(),
				isConfigured(SERVER_NAME) ? serverName : storedSettings.serverName(),
				isConfigured(SERVER_ID) ? serverId : storedSettings.serverId());
	}

	boolean isConfigured(String variable) {
		return configuredVariables.contains(variable);
	}
}