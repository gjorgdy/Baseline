package eu.hexasis.baseline.protocol;

public record BaselineEvent(
		String sourceServerId,
		String sourceServerName,
		String channel,
		int color,
		String title,
		String icon,
		String image,
		String content,
		String author) {
	public BaselineEvent(
			String sourceServerId, String sourceServerName, String channel, int color,
			String title, String icon, String image, String content) {
		this(sourceServerId, sourceServerName, channel, color, title, icon, image, content, null);
	}
}
