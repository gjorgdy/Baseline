package eu.hexasis.baseline.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class BaselineServerStatusCodec {
	private BaselineServerStatusCodec() {
	}

	static String encode(BaselineServerStatus status) {
		validate(status);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", status.serverId());
		data.addProperty("server_name", status.serverName());
		data.addProperty("platform", status.platform());
		data.addProperty("server_started_at_millis", status.serverStartedAtMillis());
		data.addProperty("max_players", status.maxPlayers());
		JsonArray players = new JsonArray();
		for (BaselineServerStatus.Player player : status.players()) {
			JsonObject playerData = new JsonObject();
			playerData.addProperty("id", player.id().toString());
			playerData.addProperty("username", player.username());
			if (player.ipAddress() != null) {
				playerData.addProperty("ip_address", player.ipAddress());
			}
			players.add(playerData);
		}
		data.add("players", players);
		return BaselineProtocol.frame("STATUS", data);
	}

	static BaselineServerStatus decode(BaselineProtocol.Frame frame) {
		if (!frame.type().equals("STATUS")) {
			throw new IllegalArgumentException("Expected a STATUS frame");
		}
		JsonObject data = frame.data();
		String serverId = BaselineProtocol.requireString(data, "server_id");
		String serverName = BaselineProtocol.requireString(data, "server_name");
		String platform = BaselineProtocol.requireString(data, "platform");
		boolean hasServerStartedAtMillis = data.has("server_started_at_millis");
		long serverStartedAtMillis = hasServerStartedAtMillis
				? BaselineProtocol.requireLong(data, "server_started_at_millis") : 0;
		if (hasServerStartedAtMillis && serverStartedAtMillis < 0) {
			throw new IllegalArgumentException("Status server start timestamp is invalid");
		}
		long uptimeSeconds;
		if (data.has("uptime_seconds")) {
			uptimeSeconds = BaselineProtocol.requireLong(data, "uptime_seconds");
		} else if (hasServerStartedAtMillis) {
			uptimeSeconds = elapsedUptimeSeconds(serverStartedAtMillis);
		} else {
			throw new IllegalArgumentException(
					"Status must include 'server_started_at_millis' or legacy 'uptime_seconds'");
		}
		int maxPlayers = BaselineProtocol.requireInt(data, "max_players");
		JsonElement playersElement = data.get("players");
		if (playersElement == null || !playersElement.isJsonArray()) {
			throw new IllegalArgumentException("Frame field 'players' must be an array");
		}
		List<BaselineServerStatus.Player> players = new ArrayList<>();
		for (JsonElement element : playersElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Status players must be objects");
			}
			JsonObject player = element.getAsJsonObject();
			String id = BaselineProtocol.requireString(player, "id");
			UUID playerId;
			try {
				playerId = UUID.fromString(id);
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Status player ID must be a UUID", e);
			}
			if (!playerId.toString().equals(id)) {
				throw new IllegalArgumentException("Status player ID must be canonical");
			}
			String ipAddress = optionalString(player, "ip_address");
			players.add(new BaselineServerStatus.Player(
					playerId, BaselineProtocol.requireString(player, "username"), ipAddress));
		}
		BaselineServerStatus status = !hasServerStartedAtMillis
				? new BaselineServerStatus(serverId, serverName, uptimeSeconds, maxPlayers, players, platform)
				: new BaselineServerStatus(
						serverId, serverName, uptimeSeconds, serverStartedAtMillis, maxPlayers, players, platform);
		validate(status);
		return status;
	}

	private static void validate(BaselineServerStatus status) {
		if (!BaselineProtocol.isValidServerId(status.serverId())) {
			throw new IllegalArgumentException("Status server ID is invalid");
		}
		if (status.serverName() == null || status.serverName().isBlank() || status.serverName().length() > 128) {
			throw new IllegalArgumentException("Status server name must be 1-128 characters");
		}
		BaselinePlatform.fromId(status.platform());
		if (status.uptimeSeconds() < 0 || status.serverStartedAtMillis() < 0 || status.maxPlayers() < 0) {
			throw new IllegalArgumentException(
					"Status uptime, start timestamp, player count, or maximum player count is invalid");
		}
		for (BaselineServerStatus.Player player : status.players()) {
			if (player.id() == null || player.username() == null
					|| player.username().isBlank() || player.username().length() > 128) {
				throw new IllegalArgumentException("Status player identity is invalid");
			}
			if (player.ipAddress() != null && !BaselineIpAddress.isValid(player.ipAddress())) {
				throw new IllegalArgumentException("Status player IP address is invalid");
			}
		}
	}

	private static long elapsedUptimeSeconds(long serverStartedAtMillis) {
		long currentTimeMillis = System.currentTimeMillis();
		return serverStartedAtMillis >= currentTimeMillis
				? 0 : (currentTimeMillis - serverStartedAtMillis) / 1_000;
	}

	private static String optionalString(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || value.isJsonNull()) {
			return null;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a string or null");
		}
		return value.getAsString();
	}
}