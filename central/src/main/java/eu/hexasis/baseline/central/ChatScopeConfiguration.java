package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.Map;
import java.util.regex.Pattern;

final class ChatScopeConfiguration {
	private static final Pattern SCOPE_NAME_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	private final String networkScope;
	private final String generalChannelName;
	private final Map<String, String> serverScopes;

	ChatScopeConfiguration(String networkScope, String generalChannelName, Map<String, String> serverScopes) {
		validateName(networkScope, "Network scope");
		validateName(generalChannelName, "General channel name");
		for (var entry : serverScopes.entrySet()) {
			if (entry.getKey() == null || !BaselineProtocol.isValidServerId(entry.getKey())) {
				throw new IllegalArgumentException("Server scope keys must be valid server IDs");
			}
			validateName(entry.getValue(), "Server scope");
			if (networkScope.equals(entry.getValue())) {
				throw new IllegalArgumentException("A local scope cannot equal the network scope");
			}
		}
		this.networkScope = networkScope;
		this.generalChannelName = generalChannelName;
		this.serverScopes = Map.copyOf(serverScopes);
	}

	static void validateName(String name, String description) {
		if (name == null || name.length() > 128 || !SCOPE_NAME_PATTERN.matcher(name).matches()) {
			throw new IllegalArgumentException(
					description + " must be 1-128 characters of lowercase kebab case");
		}
	}

	String networkScope() {
		return networkScope;
	}

	String generalChannelName() {
		return generalChannelName;
	}

	String serverScope(String serverId) {
		return serverScopes.getOrDefault(serverId, serverId);
	}

	String globalChannel() {
		return channelForScope(networkScope);
	}

	String serverChannel(String serverId) {
		return channelForScope(serverScope(serverId));
	}

	boolean canPublish(String serverId, String channel) {
		return globalChannel().equals(channel) || serverChannel(serverId).equals(channel);
	}

	boolean canReceive(String serverId, String channel) {
		return globalChannel().equals(channel) || serverChannel(serverId).equals(channel);
	}

	boolean isKnownChannel(String channel) {
		if (globalChannel().equals(channel)) {
			return true;
		}
		return serverScopes.values().stream()
				.anyMatch(scope -> channelForScope(scope).equals(channel));
	}

	boolean isKnownScope(String scope) {
		return networkScope.equals(scope) || serverScopes.containsValue(scope);
	}

	Map<String, String> serverScopes() {
		return serverScopes;
	}

	private String channelForScope(String scope) {
		return BaselineProtocol.channelForScope(scope, generalChannelName);
	}
}