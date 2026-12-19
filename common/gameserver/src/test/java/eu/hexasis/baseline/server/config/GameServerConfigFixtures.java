package eu.hexasis.baseline.server.config;

import com.google.gson.JsonObject;

public final class GameServerConfigFixtures {
	private GameServerConfigFixtures() {
	}

	public static GameServerConfig forServer(
			String platform, String serverId, String serverName, String centralServerUrl, boolean whitelistEnabled) {
		JsonObject configuration = new JsonObject();

		JsonObject platformConfiguration = new JsonObject();
		platformConfiguration.addProperty("id", platform);
		configuration.add("platform", platformConfiguration);

		JsonObject centralServer = new JsonObject();
		centralServer.addProperty("url", centralServerUrl);
		centralServer.add("access_token", null);
		configuration.add("central_server", centralServer);

		JsonObject thisServer = new JsonObject();
		thisServer.addProperty("id", serverId);
		thisServer.addProperty("display_name", serverName);
		thisServer.add("profile_picture_url", null);
		thisServer.addProperty("label", "S");
		thisServer.addProperty("color", "#123456");
		configuration.add("this_server", thisServer);

		JsonObject whitelist = new JsonObject();
		whitelist.addProperty("enabled", whitelistEnabled);
		whitelist.add("server_id", null);
		whitelist.addProperty("role_id", "whitelist");
		configuration.add("whitelist", whitelist);
		configuration.add("events", new JsonObject());
		configuration.add("language", new JsonObject());

		return GameServerConfig.fromJson(configuration);
	}
}