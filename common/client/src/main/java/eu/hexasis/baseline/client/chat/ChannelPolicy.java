package eu.hexasis.baseline.client.chat;

public final class ChannelPolicy {
	private ChannelPolicy() {
	}

	public static boolean isEnabled(boolean singleplayer, boolean publishedToLan) {
		return !singleplayer || publishedToLan;
	}
}