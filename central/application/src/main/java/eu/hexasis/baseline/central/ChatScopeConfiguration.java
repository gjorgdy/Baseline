package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.regex.Pattern;

final class ChatScopeConfiguration {
	private static final Pattern SCOPE_NAME_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	private final String networkScope;
	private final String generalChannelName;

	ChatScopeConfiguration(String networkScope, String generalChannelName) {
		validateName(networkScope, "Network scope");
		validateName(generalChannelName, "General channel name");
		this.networkScope = networkScope;
		this.generalChannelName = generalChannelName;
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

	String globalChannel() {
		return channelForScope(networkScope);
	}

	String serverChannel(String serverId) {
		return channelForScope(serverId);
	}

	boolean canPublish(String serverId, String channel) {
		return globalChannel().equals(channel) || serverChannel(serverId).equals(channel);
	}

	boolean canReceive(String serverId, String channel) {
		return globalChannel().equals(channel) || serverChannel(serverId).equals(channel);
	}

	boolean isNetworkChannel(String channel) {
		return globalChannel().equals(channel);
	}

	boolean isNetworkScope(String scope) {
		return networkScope.equals(scope);
	}

	private String channelForScope(String scope) {
		return BaselineProtocol.channelForScope(scope, generalChannelName);
	}
}