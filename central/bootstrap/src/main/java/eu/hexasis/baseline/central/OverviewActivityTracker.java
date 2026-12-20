package eu.hexasis.baseline.central;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

final class OverviewActivityTracker {
	static final int MAX_RECENT_PLAYER_EVENTS = 20;
	static final int MAX_PLAYER_TREND_SAMPLES = 61;
	private static final long PLAYER_TREND_SAMPLE_INTERVAL_MILLIS = 60_000;
	private static final long PLAYER_TREND_WINDOW_MILLIS = 60 * PLAYER_TREND_SAMPLE_INTERVAL_MILLIS;

	private final Clock clock;
	private final Deque<JsonObject> recentPlayerActivity = new ArrayDeque<>();
	private final Deque<JsonObject> activityTrend = new ArrayDeque<>();

	OverviewActivityTracker() {
		this(Clock.systemUTC());
	}

	OverviewActivityTracker(Clock clock) {
		this.clock = Objects.requireNonNull(clock);
		sampleOnlinePlayerCount(0, clock.millis());
	}

	synchronized void recordPlayerPresence(BaselineOnlinePlayer player, String serverName, boolean online) {
		JsonObject activity = new JsonObject();
		activity.addProperty("type", online ? "join" : "leave");
		activity.addProperty("playerName", player.username() == null || player.username().isBlank()
				? player.playerId().toString() : player.username());
		activity.addProperty("platform", player.platform());
		activity.addProperty("serverName", serverName == null || serverName.isBlank()
				? player.serverId() : serverName);
		activity.addProperty("occurredAtMillis", clock.millis());
		recentPlayerActivity.addFirst(activity);
		while (recentPlayerActivity.size() > MAX_RECENT_PLAYER_EVENTS) {
			recentPlayerActivity.removeLast();
		}
	}

	synchronized void sampleOnlinePlayerCount(int onlinePlayerCount) {
		sampleOnlinePlayerCount(onlinePlayerCount, clock.millis());
	}

	synchronized void sampleOnlinePlayerCount(int onlinePlayerCount, long sampledAtMillis) {
		if (onlinePlayerCount < 0) {
			throw new IllegalArgumentException("Online player count cannot be negative");
		}
		long bucketTimestamp = Math.floorDiv(sampledAtMillis, PLAYER_TREND_SAMPLE_INTERVAL_MILLIS)
				* PLAYER_TREND_SAMPLE_INTERVAL_MILLIS;
		JsonObject sample = new JsonObject();
		sample.addProperty("timestamp", bucketTimestamp);
		sample.addProperty("onlinePlayers", onlinePlayerCount);
		while (!activityTrend.isEmpty()
				&& activityTrend.peekLast().get("timestamp").getAsLong() >= bucketTimestamp) {
			activityTrend.removeLast();
		}
		activityTrend.addLast(sample);
		long oldestRetainedTimestamp = bucketTimestamp - PLAYER_TREND_WINDOW_MILLIS;
		while (!activityTrend.isEmpty()
				&& activityTrend.peekFirst().get("timestamp").getAsLong() < oldestRetainedTimestamp) {
			activityTrend.removeFirst();
		}
		while (activityTrend.size() > MAX_PLAYER_TREND_SAMPLES) {
			activityTrend.removeFirst();
		}
	}

	synchronized JsonObject snapshot() {
		JsonObject snapshot = new JsonObject();
		JsonArray recentActivity = new JsonArray();
		recentPlayerActivity.forEach(activity -> recentActivity.add(activity.deepCopy()));
		snapshot.add("recentPlayerActivity", recentActivity);
		JsonArray trend = new JsonArray();
		activityTrend.forEach(sample -> trend.add(sample.deepCopy()));
		snapshot.add("activityTrend", trend);
		return snapshot;
	}
}