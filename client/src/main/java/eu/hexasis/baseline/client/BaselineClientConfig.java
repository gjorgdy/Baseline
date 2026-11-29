package eu.hexasis.baseline.client;

public record BaselineClientConfig(
		String host,
		int port,
		String serverId,
		String serverName,
		String channelLabel,
		String channelColorHex) {
	public BaselineClientConfig {
		if (channelLabel == null || channelLabel.isBlank()) {
			throw new IllegalArgumentException("Channel label must not be blank");
		}
		if (channelColorHex == null || !channelColorHex.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Channel color must be a hex value in #RRGGBB format");
		}
	}

	public static BaselineClientConfig fromEnvironment(
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) {
		return new BaselineClientConfig(
				setting("BASELINE_HOST", "127.0.0.1"),
				Integer.parseInt(setting("BASELINE_PORT", "25579")),
				setting("BASELINE_SERVER_ID", defaultServerId),
				setting("BASELINE_SERVER_NAME", defaultServerName),
				defaultChannelLabel,
				defaultChannelColorHex);
	}

	private static String setting(String name, String fallback) {
		String value = System.getenv(name);
		return value == null || value.isBlank() ? fallback : value;
	}
}
