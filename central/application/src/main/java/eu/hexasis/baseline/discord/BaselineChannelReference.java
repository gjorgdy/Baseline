package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.regex.Pattern;

/** Identifies a Baseline channel by its nullable server scope and channel ID. */
public record BaselineChannelReference(String serverId, String channelId) {
	private static final Pattern CHANNEL_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:[a-z0-9_-]*[a-z0-9]+)?");

	public BaselineChannelReference {
		if (serverId != null && !BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Server ID must be lowercase kebab case");
		}
		if (channelId == null || channelId.length() > 128 || !CHANNEL_ID_PATTERN.matcher(channelId).matches()) {
			throw new IllegalArgumentException("Channel ID must use lowercase letters, numbers, underscores, or hyphens");
		}
	}

	/** Parses a canonical channel reference or the configured legacy global-channel reference. */
	public static BaselineChannelReference parse(String reference, String globalChannel) {
		return parse(reference, globalChannel, null);
	}

	/** Parses a channel reference, treating the configured Central Server ID as an alias for global scope. */
	public static BaselineChannelReference parse(String reference, String globalChannel, String globalServerId) {
		if (reference == null || reference.indexOf('/') <= 0
				|| reference.indexOf('/') != reference.lastIndexOf('/')) {
			throw new IllegalArgumentException("Channel must use server-id/channel-id format");
		}
		String serverId = reference.substring(0, reference.indexOf('/'));
		String channelId = reference.substring(reference.indexOf('/') + 1);
		if (serverId.equals("*") || serverId.equals(globalServerId)) {
			return new BaselineChannelReference(null, channelId);
		}
		String globalChannelId = globalChannel == null || !globalChannel.contains("/")
				? null : globalChannel.substring(globalChannel.indexOf('/') + 1);
		if (reference.equals(globalChannel)
				|| (channelId.equals(globalChannelId) && serverId.equals("baseline"))) {
			return new BaselineChannelReference(null, channelId);
		}
		return new BaselineChannelReference(serverId, channelId);
	}

	/** Returns the canonical reference, using {@code *} for global channels. */
	public String format() {
		return (serverId == null ? "*" : serverId) + "/" + channelId;
	}

	public String format(String globalServerId) {
		return (serverId == null ? globalServerId : serverId) + "/" + channelId;
	}
}