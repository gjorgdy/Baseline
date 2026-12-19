package eu.hexasis.baseline.hytale;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.server.config.GameServerConfig;

final class HytaleTestConfig {
	private HytaleTestConfig() {
	}

	static GameServerConfig create() {
		JsonObject configuration = new JsonObject();
		JsonObject platform = new JsonObject();
		platform.addProperty("id", "hytale");
		configuration.add("platform", platform);

		JsonObject centralServer = new JsonObject();
		centralServer.addProperty("url", "ws://127.0.0.1:25579/baseline");
		centralServer.add("access_token", null);
		configuration.add("central_server", centralServer);

		JsonObject thisServer = new JsonObject();
		thisServer.addProperty("id", "survival");
		thisServer.addProperty("display_name", "Survival");
		thisServer.add("profile_picture_url", null);
		thisServer.addProperty("label", "H");
		thisServer.addProperty("color", "#55FFFF");
		configuration.add("this_server", thisServer);

		JsonObject whitelist = new JsonObject();
		whitelist.addProperty("enabled", false);
		whitelist.add("server_id", null);
		whitelist.addProperty("role_id", "whitelist");
		configuration.add("whitelist", whitelist);
		configuration.add("events", new JsonObject());
		configuration.add("language", new JsonObject());
		return GameServerConfig.fromJson(configuration);
	}
}