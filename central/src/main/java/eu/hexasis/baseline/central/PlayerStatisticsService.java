package eu.hexasis.baseline.central;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.ChatRelayVolume;
import eu.hexasis.baseline.central.objects.Link;
import eu.hexasis.baseline.central.objects.PlayerSession;
import eu.hexasis.baseline.central.objects.PlayerSessionLocation;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;

import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Builds privacy-preserving player and relay summaries for the operator dashboard. */
final class PlayerStatisticsService {
	private static final long HOUR_MILLIS = 60L * 60 * 1000;
	private static final long DAY_MILLIS = 24 * HOUR_MILLIS;
	private static final long WEEK_MILLIS = 7 * DAY_MILLIS;
	private static final long RETENTION_MILLIS = 180 * DAY_MILLIS;
	private static final Map<String, Long> RANGE_MILLIS = Map.of(
			"24h", DAY_MILLIS,
			"7d", WEEK_MILLIS,
			"30d", 30 * DAY_MILLIS,
			"90d", 90 * DAY_MILLIS);
	private static final DateTimeFormatter HOUR_LABEL = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
			.withZone(ZoneOffset.UTC);
	private static final DateTimeFormatter DAY_LABEL = DateTimeFormatter.ofPattern("MMM d", Locale.ROOT)
			.withZone(ZoneOffset.UTC);
	private final AccountService accounts;
	private final BaselineServer server;

	PlayerStatisticsService(AccountService accounts, BaselineServer server) {
		this.accounts = accounts;
		this.server = server;
	}

	JsonObject statistics(String range, String serverId, String userIdValue) throws SQLException {
		Long rangeMillis = RANGE_MILLIS.get(range);
		if (rangeMillis == null) {
			throw new IllegalArgumentException("Statistics range must be 24h, 7d, 30d, or 90d");
		}
		if (serverId != null && !accounts.isRegisteredServer(serverId)) {
			throw new IllegalArgumentException("Statistics server is not registered");
		}
		UUID userId = parseUserId(userIdValue);
		Map<UUID, UUID> userIdsByMinecraft = new HashMap<>();
		JsonArray userOptions = new JsonArray();
		List<Account> linkedUsers = accounts.list().stream()
				.filter(account -> account.links().stream().anyMatch(link -> link.platform().equals("minecraft")))
				.sorted(Comparator.comparing(PlayerStatisticsService::userLabel, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(account -> account.id().toString()))
				.toList();
		for (Account account : linkedUsers) {
			for (Link link : account.links()) {
				if (link.platform().equals("minecraft")) {
					userIdsByMinecraft.put(UUID.fromString(link.externalId()), account.id());
				}
			}
			JsonObject option = new JsonObject();
			option.addProperty("userId", account.id().toString());
			option.addProperty("label", userLabel(account));
			userOptions.add(option);
		}

		long now = System.currentTimeMillis();
		long rangeStart = now - rangeMillis;
		long historyStart = now - RETENTION_MILLIS;
		List<PlayerSession> history = accounts.playerSessionsBetween(historyStart, now + 1, serverId, userId);
		List<PlayerSession> rangeSessions = history.stream()
				.filter(session -> overlaps(session, rangeStart, now))
				.toList();
		Set<UUID> uniquePlayers = new HashSet<>();
		Set<UUID> firstTimePlayerIds = new HashSet<>();
		Map<UUID, Long> firstSeen = new HashMap<>();
		for (PlayerSession session : history) {
			firstSeen.merge(session.userId(), session.startedAtMillis(), Math::min);
		}
		long firstTimePlayers = 0;
		ArrayList<Long> sessionDurations = new ArrayList<>();
		long totalPlaytimeMillis = 0;
		for (PlayerSession session : rangeSessions) {
			uniquePlayers.add(session.userId());
			if (firstSeen.get(session.userId()) >= rangeStart) {
				firstTimePlayerIds.add(session.userId());
			}
			long durationMillis = durationInRange(session, rangeStart, now, now);
			if (durationMillis > 0) {
				sessionDurations.add(durationMillis);
				totalPlaytimeMillis += durationMillis;
			}
		}
		firstTimePlayers = firstTimePlayerIds.size();
		sessionDurations.sort(Long::compareTo);
		long averageSessionMillis = sessionDurations.isEmpty() ? 0
				: totalPlaytimeMillis / sessionDurations.size();
		long medianSessionMillis = median(sessionDurations);

		JsonObject response = new JsonObject();
		response.addProperty("range", range);
		response.addProperty("rangeStart", rangeStart);
		response.addProperty("rangeEnd", now);
		response.addProperty("userId", userId == null ? null : userId.toString());
		response.addProperty("uniquePlayers", uniquePlayers.size());
		response.addProperty("firstTimePlayers", firstTimePlayers);
		response.addProperty("returningPlayers", uniquePlayers.size() - firstTimePlayers);
		response.addProperty("sessionCount", rangeSessions.size());
		response.addProperty("totalPlaytimeMillis", totalPlaytimeMillis);
		response.addProperty("averageSessionMillis", averageSessionMillis);
		response.addProperty("medianSessionMillis", medianSessionMillis);
		response.addProperty("dailyPeak", peakConcurrency(history, now - DAY_MILLIS, now, now));
		response.addProperty("weeklyPeak", peakConcurrency(history, now - WEEK_MILLIS, now, now));
		response.add("live", liveCounts(serverId, userId, userIdsByMinecraft));
		response.add("activity", activity(rangeSessions, rangeStart, now, range.equals("24h")));
		response.add("serverEngagement", serverEngagement(rangeSessions, rangeStart, now, serverId));
		response.add("chatRelayVolume", chatRelayVolume(accounts.chatRelayVolume(rangeStart, now + 1, serverId)));
		response.add("serverOptions", serverOptions());
		response.add("userOptions", userOptions);
		return response;
	}

	JsonObject sessionGeography(String range, String serverId) throws SQLException {
		Long rangeMillis = RANGE_MILLIS.get(range);
		if (rangeMillis == null) {
			throw new IllegalArgumentException("Geography range must be 24h, 7d, 30d, or 90d");
		}
		if (serverId != null && !accounts.isRegisteredServer(serverId)) {
			throw new IllegalArgumentException("Geography server is not registered");
		}
		long now = System.currentTimeMillis();
		JsonObject response = new JsonObject();
		response.addProperty("range", range);
		if (serverId != null) {
			response.addProperty("serverId", serverId);
		}
		JsonArray locations = new JsonArray();
		for (PlayerSessionLocation location : accounts.playerSessionLocationsBetween(
				now - rangeMillis, now + 1, serverId)) {
			JsonObject point = new JsonObject();
			point.addProperty("city", location.city());
			point.addProperty("region", location.region());
			point.addProperty("country", location.country());
			point.addProperty("countryCode", location.countryCode());
			point.addProperty("latitude", location.latitude());
			point.addProperty("longitude", location.longitude());
			point.addProperty("sessionCount", location.sessionCount());
			point.addProperty("playerCount", location.playerCount());
			locations.add(point);
		}
		response.add("locations", locations);
		return response;
	}

	private static UUID parseUserId(String userIdValue) {
		if (userIdValue == null || userIdValue.isBlank()) {
			return null;
		}
		try {
			UUID userId = UUID.fromString(userIdValue);
			if (!userId.toString().equalsIgnoreCase(userIdValue)) {
				throw new IllegalArgumentException();
			}
			return userId;
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("Statistics user must be a Baseline account UUID", exception);
		}
	}

	private static String userLabel(Account account) {
		return account.nickname() == null || account.nickname().isBlank()
				? "User " + account.id().toString().substring(0, 8) : account.nickname();
	}

	private JsonObject liveCounts(
			String serverFilter, UUID userFilter, Map<UUID, UUID> userIdsByMinecraft) throws SQLException {
		Map<String, Set<UUID>> playersByServer = new HashMap<>();
		Set<UUID> networkPlayers = new HashSet<>();
		for (BaselineOnlinePlayer player : server.onlinePlayers()) {
			if (serverFilter != null && !serverFilter.equals(player.serverId())) {
				continue;
			}
			UUID accountId = userIdsByMinecraft.get(player.playerId());
			if (userFilter != null && !userFilter.equals(accountId)) {
				continue;
			}
			UUID countedPlayerId = userFilter == null ? player.playerId() : accountId;
			playersByServer.computeIfAbsent(player.serverId(), ignored -> new HashSet<>()).add(countedPlayerId);
			networkPlayers.add(countedPlayerId);
		}
		Map<String, String> connectedServers = server.connectedServerNames();
		long connectedServerCount = connectedServers.keySet().stream()
				.filter(serverId -> serverFilter == null || serverFilter.equals(serverId))
				.count();
		JsonObject live = new JsonObject();
		live.addProperty("playersNow", networkPlayers.size());
		live.addProperty("connectedGameServers", connectedServerCount);
		JsonArray byServer = new JsonArray();
		Map<String, String> configuredServers = accounts.serverDisplayNames();
		configuredServers.entrySet().stream()
				.filter(entry -> serverFilter == null || serverFilter.equals(entry.getKey()))
				.sorted(Map.Entry.comparingByKey())
				.forEach(entry -> {
					JsonObject serverJson = new JsonObject();
					serverJson.addProperty("serverId", entry.getKey());
					serverJson.addProperty("name", entry.getValue());
					serverJson.addProperty("playersNow",
							playersByServer.getOrDefault(entry.getKey(), Set.of()).size());
					serverJson.addProperty("connected", connectedServers.containsKey(entry.getKey()));
					byServer.add(serverJson);
				});
		live.add("byServer", byServer);
		return live;
	}

	private JsonArray activity(List<PlayerSession> sessions, long rangeStart, long now, boolean hourly) {
		long bucketMillis = hourly ? HOUR_MILLIS : DAY_MILLIS;
		long firstBucket = Math.floorDiv(rangeStart, bucketMillis) * bucketMillis;
		Map<Long, Set<UUID>> activePlayers = new TreeMap<>();
		Map<Long, Long> joins = new HashMap<>();
		for (long bucket = firstBucket; bucket < now; bucket += bucketMillis) {
			activePlayers.put(bucket, new HashSet<>());
			joins.put(bucket, 0L);
		}
		for (PlayerSession session : sessions) {
			if (session.startedAtMillis() >= rangeStart && session.startedAtMillis() < now) {
				long joinBucket = Math.floorDiv(session.startedAtMillis(), bucketMillis) * bucketMillis;
				joins.computeIfPresent(joinBucket, (ignored, count) -> count + 1);
			}
			long start = Math.max(rangeStart, session.startedAtMillis());
			long end = Math.min(now, session.endedAtMillis() == null ? now : session.endedAtMillis());
			for (long bucket = Math.floorDiv(start, bucketMillis) * bucketMillis;
					bucket < end; bucket += bucketMillis) {
				Set<UUID> players = activePlayers.get(bucket);
				if (players != null) {
					players.add(session.userId());
				}
			}
		}
		JsonArray points = new JsonArray();
		for (Map.Entry<Long, Set<UUID>> bucket : activePlayers.entrySet()) {
			JsonObject point = new JsonObject();
			point.addProperty("bucketStart", bucket.getKey());
			point.addProperty("label", (hourly ? HOUR_LABEL : DAY_LABEL).format(Instant.ofEpochMilli(bucket.getKey())));
			point.addProperty("joins", joins.getOrDefault(bucket.getKey(), 0L));
			point.addProperty("activePlayers", bucket.getValue().size());
			points.add(point);
		}
		return points;
	}

	private JsonArray serverEngagement(
			List<PlayerSession> sessions, long rangeStart, long now, String serverFilter) throws SQLException {
		Map<String, Set<UUID>> playersByServer = new HashMap<>();
		Map<String, Long> sessionsByServer = new HashMap<>();
		Map<String, Long> playtimeByServer = new HashMap<>();
		for (PlayerSession session : sessions) {
			playersByServer.computeIfAbsent(session.serverId(), ignored -> new HashSet<>()).add(session.userId());
			sessionsByServer.merge(session.serverId(), 1L, Long::sum);
			playtimeByServer.merge(session.serverId(), durationInRange(session, rangeStart, now, now), Long::sum);
		}
		JsonArray engagement = new JsonArray();
		Map<String, String> serverNames = accounts.serverDisplayNames();
		serverNames.entrySet().stream()
				.filter(entry -> serverFilter == null || serverFilter.equals(entry.getKey()))
				.sorted(Map.Entry.comparingByKey())
				.forEach(entry -> {
					JsonObject serverJson = new JsonObject();
					String serverId = entry.getKey();
					serverJson.addProperty("serverId", serverId);
					serverJson.addProperty("name", entry.getValue());
					serverJson.addProperty("uniquePlayers", playersByServer.getOrDefault(serverId, Set.of()).size());
					serverJson.addProperty("sessions", sessionsByServer.getOrDefault(serverId, 0L));
					serverJson.addProperty("playtimeMillis", playtimeByServer.getOrDefault(serverId, 0L));
					engagement.add(serverJson);
				});
		return engagement;
	}

	private JsonArray chatRelayVolume(List<ChatRelayVolume> volume) {
		JsonArray result = new JsonArray();
		for (ChatRelayVolume row : volume) {
			JsonObject item = new JsonObject();
			item.addProperty("serverId", row.serverId());
			item.addProperty("platform", row.platform());
			item.addProperty("messages", row.messages());
			item.addProperty("fanoutFailures", row.fanoutFailures());
			result.add(item);
		}
		return result;
	}

	private JsonArray serverOptions() throws SQLException {
		JsonArray options = new JsonArray();
		accounts.serverDisplayNames().entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.forEach(entry -> {
					JsonObject option = new JsonObject();
					option.addProperty("serverId", entry.getKey());
					option.addProperty("name", entry.getValue());
					options.add(option);
				});
		return options;
	}

	private static boolean overlaps(PlayerSession session, long start, long end) {
		long sessionEnd = session.endedAtMillis() == null ? end : session.endedAtMillis();
		return session.startedAtMillis() < end && sessionEnd > start;
	}

	private static long durationInRange(PlayerSession session, long start, long end, long now) {
		long sessionStart = Math.max(start, session.startedAtMillis());
		long sessionEnd = Math.min(end, session.endedAtMillis() == null ? now : session.endedAtMillis());
		return Math.max(0, sessionEnd - sessionStart);
	}

	private static long peakConcurrency(List<PlayerSession> sessions, long start, long end, long now) {
		Map<Long, Map<UUID, Integer>> deltas = new TreeMap<>();
		for (PlayerSession session : sessions) {
			long sessionStart = Math.max(start, session.startedAtMillis());
			long sessionEnd = Math.min(end, session.endedAtMillis() == null ? now : session.endedAtMillis());
			if (sessionEnd <= sessionStart) {
				continue;
			}
			deltas.computeIfAbsent(sessionStart, ignored -> new HashMap<>()).merge(session.userId(), 1, Integer::sum);
			deltas.computeIfAbsent(sessionEnd, ignored -> new HashMap<>()).merge(session.userId(), -1, Integer::sum);
		}
		Map<UUID, Integer> activeSessions = new HashMap<>();
		long activePlayers = 0;
		long peak = 0;
		for (Map<UUID, Integer> bucket : deltas.values()) {
			for (Map.Entry<UUID, Integer> delta : bucket.entrySet()) {
				int previous = activeSessions.getOrDefault(delta.getKey(), 0);
				int current = previous + delta.getValue();
				if (previous <= 0 && current > 0) {
					activePlayers++;
				} else if (previous > 0 && current <= 0) {
					activePlayers--;
				}
				if (current <= 0) {
					activeSessions.remove(delta.getKey());
				} else {
					activeSessions.put(delta.getKey(), current);
				}
			}
			peak = Math.max(peak, activePlayers);
		}
		return peak;
	}

	private static long median(List<Long> sortedValues) {
		int size = sortedValues.size();
		if (size == 0) {
			return 0;
		}
		if (size % 2 == 1) {
			return sortedValues.get(size / 2);
		}
		return (sortedValues.get(size / 2 - 1) + sortedValues.get(size / 2)) / 2;
	}
}