package eu.hexasis.baseline.client.mention;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Holds the linked Baseline users advertised by the central relay. */
public final class MentionDirectory {
	private static final int MAX_SNAPSHOT_CHUNKS = 1_000;
	private static volatile List<BaselineUser> users = List.of();
	private static String pendingSnapshotId;
	private static int pendingChunkCount;
	private static final Map<Integer, List<BaselineUser>> pendingChunks = new HashMap<>();
	private static final Map<Integer, String> pendingFrames = new HashMap<>();
	private static volatile List<String> snapshotFrames = List.of();

	private MentionDirectory() {
	}

	/** Replaces the cached directory with Discord-linked users from a relay snapshot. */
	public static synchronized void replace(List<BaselineUser> snapshot) {
		Objects.requireNonNull(snapshot);
		users = snapshot.stream()
				.filter(user -> user.links().getOrDefault("discord", "").matches("[0-9]{1,24}"))
				.sorted(Comparator.comparing(BaselineUser::displayName, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(BaselineUser::id))
				.toList();
	}

	/** Accepts one validated chunk of a linked-user directory snapshot from central. */
	public static synchronized void acceptSnapshotChunk(JsonObject data) {
		String snapshotId = BaselineProtocol.requireString(data, "snapshot_id");
		try {
			UUID parsedSnapshotId = UUID.fromString(snapshotId);
			if (!parsedSnapshotId.toString().equalsIgnoreCase(snapshotId)) {
				throw new IllegalArgumentException("Mention snapshot ID must be canonical");
			}
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Mention snapshot ID must be a UUID", e);
		}
		int chunkIndex = requireInteger(data, "chunk_index");
		int chunkCount = requireInteger(data, "chunk_count");
		if (chunkCount < 1 || chunkCount > MAX_SNAPSHOT_CHUNKS
				|| chunkIndex < 0 || chunkIndex >= chunkCount) {
			throw new IllegalArgumentException("Mention snapshot chunk index or count is invalid");
		}
		JsonElement usersElement = data.get("users");
		if (usersElement == null || !usersElement.isJsonArray()) {
			throw new IllegalArgumentException("Mention snapshot users must be an array");
		}
		List<BaselineUser> chunkUsers = decodeUsers(usersElement.getAsJsonArray());
		if (!snapshotId.equals(pendingSnapshotId)) {
			pendingSnapshotId = snapshotId;
			pendingChunkCount = chunkCount;
			pendingChunks.clear();
			pendingFrames.clear();
		} else if (pendingChunkCount != chunkCount) {
			throw new IllegalArgumentException("Mention snapshot chunk count changed during transfer");
		}
		if (pendingChunks.putIfAbsent(chunkIndex, chunkUsers) != null) {
			throw new IllegalArgumentException("Mention snapshot contains a duplicate chunk");
		}
		pendingFrames.put(chunkIndex, BaselineProtocol.frame("MENTION_SYNC", data));
		if (pendingChunks.size() == pendingChunkCount) {
			List<BaselineUser> completedSnapshot = new ArrayList<>();
			List<String> completedFrames = new ArrayList<>();
			for (int index = 0; index < pendingChunkCount; index++) {
				completedSnapshot.addAll(pendingChunks.get(index));
				completedFrames.add(pendingFrames.get(index));
			}
			replace(completedSnapshot);
			snapshotFrames = List.copyOf(completedFrames);
			pendingSnapshotId = null;
			pendingChunkCount = 0;
			pendingChunks.clear();
			pendingFrames.clear();
		}
	}

	/** Parses and accepts one serialized mention-directory relay frame. */
	public static void acceptSnapshotFrame(String frame) {
		BaselineProtocol.Frame parsedFrame = BaselineProtocol.parseFrame(frame);
		if (!parsedFrame.type().equals("MENTION_SYNC")) {
			throw new IllegalArgumentException("Expected a MENTION_SYNC frame");
		}
		acceptSnapshotChunk(parsedFrame.data());
	}

	/** Clears the cached directory and any incomplete snapshot. */
	public static synchronized void clear() {
		users = List.of();
		pendingSnapshotId = null;
		pendingChunkCount = 0;
		pendingChunks.clear();
		pendingFrames.clear();
		snapshotFrames = List.of();
	}

	/** Returns an immutable snapshot of linked users available for completion and display. */
	public static List<BaselineUser> users() {
		return users;
	}

	/** Finds a linked user by its stable Baseline account ID. */
	public static BaselineUser find(UUID accountId) {
		return users.stream().filter(user -> user.id().equals(accountId)).findFirst().orElse(null);
	}

	/** Returns the account details shown when a Minecraft user hovers a Baseline tag. */
	public static String tooltipText(UUID accountId) {
		BaselineUser user = find(accountId);
		if (user == null) {
			return null;
		}
		StringBuilder tooltip = new StringBuilder("Baseline user: ").append(user.displayName())
				.append("\nBaseline account: ").append(user.id());
		String discordId = user.links().get("discord");
		if (discordId != null) {
			tooltip.append("\nDiscord ID: ").append(discordId);
		}
		String minecraftId = user.links().get("minecraft");
		if (minecraftId != null) {
			tooltip.append("\nMinecraft UUID: ").append(minecraftId);
		}
		return tooltip.toString();
	}

	/** Returns the last complete set of relay frames for newly connected Minecraft clients. */
	public static List<String> snapshotFrames() {
		return snapshotFrames;
	}

	private static List<BaselineUser> decodeUsers(JsonArray users) {
		List<BaselineUser> decodedUsers = new ArrayList<>();
		for (JsonElement element : users) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Mention snapshot users must be objects");
			}
			BaselineUser user = BaselineProtocol.decodeUser(element.getAsJsonObject());
			if (!user.links().getOrDefault("discord", "").matches("[0-9]{1,24}")) {
				throw new IllegalArgumentException("Mention snapshot user must have a linked Discord identity");
			}
			if (user.nickname() != null && (user.nickname().isBlank() || user.nickname().length() > 128)) {
				throw new IllegalArgumentException("Mention snapshot nickname must be 1-128 non-blank characters");
			}
			decodedUsers.add(user);
		}
		return List.copyOf(decodedUsers);
	}

	private static int requireInteger(JsonObject data, String field) {
		JsonElement value = data.get(field);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Mention snapshot field '" + field + "' must be an integer");
		}
		try {
			int integer = value.getAsInt();
			if (value.getAsDouble() != integer) {
				throw new IllegalArgumentException(
						"Mention snapshot field '" + field + "' must be an integer");
			}
			return integer;
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Mention snapshot field '" + field + "' must be an integer", e);
		}
	}
}