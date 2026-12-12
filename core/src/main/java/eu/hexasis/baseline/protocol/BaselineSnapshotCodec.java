package eu.hexasis.baseline.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class BaselineSnapshotCodec {
	private BaselineSnapshotCodec() {
	}

	static String encodeSyncChunk(BaselineSyncChunk chunk) {
		validateSyncChunk(chunk);
		JsonObject data = new JsonObject();
		data.addProperty("snapshot_id", chunk.snapshotId());
		data.addProperty("chunk_index", chunk.chunkIndex());
		data.addProperty("chunk_count", chunk.chunkCount());
		JsonArray onlinePlayers = new JsonArray();
		chunk.onlinePlayers().forEach(player -> onlinePlayers.add(BaselineProtocol.encodeOnlinePlayer(player)));
		data.add("online_players", onlinePlayers);
		data.add("mention_users", new JsonArray());
		return BaselineProtocol.frame("SYNC", data);
	}

	static BaselineSyncChunk decodeSyncChunk(BaselineProtocol.Frame frame) {
		if (!frame.type().equals("SYNC")) {
			throw new IllegalArgumentException("Expected a SYNC frame");
		}
		JsonObject data = frame.data();
		JsonElement playersElement = data.get("online_players");
		if (playersElement == null || !playersElement.isJsonArray()) {
			throw new IllegalArgumentException("Sync online_players must be an array");
		}
		List<BaselineOnlinePlayer> onlinePlayers = new ArrayList<>();
		for (JsonElement element : playersElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Sync online players must be objects");
			}
			onlinePlayers.add(BaselineProtocol.decodeOnlinePlayer(element.getAsJsonObject()));
		}
		BaselineSyncChunk chunk = new BaselineSyncChunk(
				BaselineProtocol.requireString(data, "snapshot_id"),
				BaselineProtocol.requireInt(data, "chunk_index"),
				BaselineProtocol.requireInt(data, "chunk_count"),
				onlinePlayers);
		validateSyncChunk(chunk);
		return chunk;
	}

	static String encodeWhitelistSnapshot(BaselineWhitelistSnapshot snapshot) {
		validateWhitelistSnapshot(snapshot);
		JsonObject data = new JsonObject();
		data.addProperty("server_id", snapshot.serverId());
		data.addProperty("snapshot_id", snapshot.snapshotId());
		data.addProperty("chunk_index", snapshot.chunkIndex());
		data.addProperty("chunk_count", snapshot.chunkCount());
		JsonArray players = new JsonArray();
		snapshot.players().forEach(profile -> players.add(encodePlayerProfile(profile)));
		data.add("players", players);
		return BaselineProtocol.frame("WHITELIST_SYNC", data);
	}

	static BaselineWhitelistSnapshot decodeWhitelistSnapshot(BaselineProtocol.Frame frame) {
		if (!frame.type().equals("WHITELIST_SYNC")) {
			throw new IllegalArgumentException("Expected a WHITELIST_SYNC frame");
		}
		JsonElement playersElement = frame.data().get("players");
		if (playersElement == null || !playersElement.isJsonArray()) {
			throw new IllegalArgumentException("Whitelist snapshot players must be an array");
		}
		List<BaselinePlayerProfile> players = new ArrayList<>();
		for (JsonElement element : playersElement.getAsJsonArray()) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Whitelist snapshot profiles must be objects");
			}
			JsonObject profile = element.getAsJsonObject();
			BaselinePlayerProfile decoded = new BaselinePlayerProfile(
					BaselineProtocol.requireCanonicalUuid(profile, "uuid"),
					BaselineProtocol.optionalString(profile, "nickname"),
					BaselineProtocol.requireString(profile, "colour"));
			BaselineProtocol.validatePlayerProfile(decoded);
			players.add(decoded);
		}
		BaselineWhitelistSnapshot snapshot = new BaselineWhitelistSnapshot(
				BaselineProtocol.requireString(frame.data(), "server_id"),
				BaselineProtocol.requireString(frame.data(), "snapshot_id"),
				BaselineProtocol.requireInt(frame.data(), "chunk_index"),
				BaselineProtocol.requireInt(frame.data(), "chunk_count"), players);
		validateWhitelistSnapshot(snapshot);
		return snapshot;
	}

	private static JsonObject encodePlayerProfile(BaselinePlayerProfile profile) {
		BaselineProtocol.validatePlayerProfile(profile);
		JsonObject data = new JsonObject();
		data.addProperty("uuid", profile.uuid().toString());
		if (profile.nickname() == null) {
			data.add("nickname", null);
		} else {
			data.addProperty("nickname", profile.nickname());
		}
		data.addProperty("colour", profile.colour());
		return data;
	}

	private static void validateSyncChunk(BaselineSyncChunk chunk) {
		if (chunk == null) {
			throw new IllegalArgumentException("Sync chunk must not be null");
		}
		try {
			UUID snapshotId = UUID.fromString(chunk.snapshotId());
			if (!snapshotId.toString().equalsIgnoreCase(chunk.snapshotId())) {
				throw new IllegalArgumentException("Sync snapshot ID must be canonical");
			}
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Sync snapshot ID must be a UUID", e);
		}
		BaselineSnapshotChunkAssembler.validateChunkBounds(
				chunk.chunkIndex(), chunk.chunkCount(), chunk.onlinePlayers().size(),
				BaselineProtocol.SYNC_CHUNK_SIZE, "Sync");
		chunk.onlinePlayers().forEach(BaselineProtocol::validateOnlinePlayer);
	}

	private static void validateWhitelistSnapshot(BaselineWhitelistSnapshot snapshot) {
		if (snapshot == null || snapshot.serverId() == null || !BaselineProtocol.isValidServerId(snapshot.serverId())) {
			throw new IllegalArgumentException("Whitelist snapshot server ID is invalid");
		}
		validateSnapshotId(snapshot.snapshotId());
		BaselineSnapshotChunkAssembler.validateChunkBounds(
				snapshot.chunkIndex(), snapshot.chunkCount(), snapshot.players().size(),
				BaselineProtocol.WHITELIST_SYNC_CHUNK_SIZE, "Whitelist");
		Set<UUID> playerIds = new HashSet<>();
		for (BaselinePlayerProfile profile : snapshot.players()) {
			BaselineProtocol.validatePlayerProfile(profile);
			if (!playerIds.add(profile.uuid())) {
				throw new IllegalArgumentException("Whitelist snapshot contains a duplicate player UUID");
			}
		}
	}

	private static void validateSnapshotId(String snapshotId) {
		if (snapshotId == null) {
			throw new IllegalArgumentException("Whitelist snapshot ID must be a UUID");
		}
		try {
			UUID parsed = UUID.fromString(snapshotId);
			if (!parsed.toString().equals(snapshotId)) {
				throw new IllegalArgumentException("Whitelist snapshot ID must be canonical");
			}
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Whitelist snapshot ID must be a canonical UUID", e);
		}
	}
}