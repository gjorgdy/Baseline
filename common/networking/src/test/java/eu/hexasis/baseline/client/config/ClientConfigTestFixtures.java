package eu.hexasis.baseline.client.config;

import com.google.gson.JsonObject;

public final class ClientConfigTestFixtures {
	private ClientConfigTestFixtures() {
	}

	public static ClientConfig forServer(String serverId, String serverName, String relayUrl) {
		return forServer(serverId, serverName, relayUrl, null);
	}

	public static ClientConfig forServer(String serverId, String serverName, String relayUrl, String serverToken) {
		JsonObject configuration = new JsonObject();

		JsonObject platform = new JsonObject();
		platform.addProperty("id", "minecraft");
		configuration.add("platform", platform);

		JsonObject centralServer = new JsonObject();
		centralServer.addProperty("url", relayUrl);
		centralServer.addProperty("access_token", serverToken);
		configuration.add("central_server", centralServer);

		JsonObject thisServer = new JsonObject();
		thisServer.addProperty("id", serverId);
		thisServer.addProperty("display_name", serverName);
		thisServer.add("profile_picture_url", null);
		thisServer.addProperty("label", "S");
		thisServer.addProperty("color", "#123456");
		configuration.add("this_server", thisServer);

		JsonObject whitelist = new JsonObject();
		whitelist.addProperty("enabled", false);
		whitelist.add("server_id", null);
		whitelist.addProperty("role_id", "whitelist");
		configuration.add("whitelist", whitelist);
		configuration.add("events", new JsonObject());
		configuration.add("language", new JsonObject());

		return ClientConfig.fromJson(configuration);
	}
}