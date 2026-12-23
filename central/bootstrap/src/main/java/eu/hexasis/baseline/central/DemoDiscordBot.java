package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;

/** Supplies a clearly labeled local-only Discord bot snapshot for the web-panel demo. */
final class DemoDiscordBot {
	static final String GUILD_NAME = "Baseline Demo Guild (simulated)";
	static final int ONLINE_USER_COUNT = 18;

	JsonObject overviewStatus() {
		JsonObject status = new JsonObject();
		status.addProperty("connected", true);
		status.addProperty("guildName", GUILD_NAME);
		status.addProperty("onlineUsers", ONLINE_USER_COUNT);
		status.addProperty("lastHeartbeatAtMillis", System.currentTimeMillis());
		status.addProperty("demo", true);
		return status;
	}
}