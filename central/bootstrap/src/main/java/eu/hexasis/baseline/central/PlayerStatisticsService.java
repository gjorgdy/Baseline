package eu.hexasis.baseline.central;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.ChatRelayVolume;
import eu.hexasis.baseline.central.objects.Link;
import eu.hexasis.baseline.central.objects.PlayerSession;
import eu.hexasis.baseline.central.objects.PlayerSessionLocation;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineUserSubscription;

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
	private static final DateTimeFormatter HOUR_LABEL = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
			.withZone(ZoneOffset.UTC);
	private static final DateTimeFormatter DAY_LABEL = DateTimeFormatter.ofPattern("MMM d", Locale.ROOT)
			.withZone(ZoneOffset.UTC);
	private final AccountService accounts;
	private final CentralServerOperations server;

	PlayerStatisticsService(AccountService accounts, CentralServerOperations server) {
		this.accounts = accounts;
		this.server = server;
	}

	JsonObject statistics(String range, String serverId, String userIdValue) throws SQLException {
		return statistics(range, serverId, userIdValue, null, null);
	}

	JsonObject statistics(String range, String serverId, String userIdValue, String startDate, String endDate)
			throws SQLException {
		if (serverId != null && !accounts.isRegisteredServer(serverId)) {
			throw new IllegalArgumentException("Statistics server is not registered");
		}
		UUID userId = parseUserId(userIdValue);
		long now = System.currentTimeMillis();
		StatisticsDateRange dateRange = StatisticsDateRange.resolve(range, startDate, endDate, now, "Statistics");
		long rangeStart = dateRange.startMillis();
		long rangeEnd = dateRange.endMillis();
		Map<BaselineUserSubscription, UUID> userIdsByGamePlayer = new HashMap<>();
		JsonArray userOptions = new JsonArray();
		List<Account> allUsers = accounts.list();
		List<Account> linkedUsers = allUsers.stream()
				.filter(account -> account.links().stream().anyMatch(
						link -> link.platform().equals("minecraft") || link.platform().equals("hytale")))
				.sorted(Comparator.comparing(PlayerStatisticsService::userLabel, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(account -> account.id().toString()))
				.toList();
		for (Account account : linkedUsers) {
			for (Link link : account.links()) {
				if (link.platform().equals("minecraft") || link.platform().equals("hytale")) {
					userIdsByGamePlayer.put(new BaselineUserSubscription(
							link.platform(), UUID.fromString(link.externalId())), account.id());
				}
			}
			JsonObject option = new JsonObject();
			option.addProperty("userId", account.id().toString());
			option.addProperty("label", userLabel(account));
			userOptions.add(option);
		}

		long historyStart = Math.max(0, now - AccountService.RETENTION_PERIOD_MILLIS);
		List<PlayerSession> history = accounts.playerSessionsBetween(historyStart, now + 1, serverId, userId);
		List<PlayerSession> rangeSessions = history.stream()
				.filter(session -> overlaps(session, rangeStart, rangeEnd))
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
			long durationMillis = durationInRange(session, rangeStart, rangeEnd, rangeEnd);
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
		response.addProperty("range", dateRange.range());
		response.addProperty("rangeStart", rangeStart);
		response.addProperty("rangeEnd", rangeEnd);
		response.addProperty("userId", userId == null ? null : userId.toString());
		response.addProperty("uniquePlayers", uniquePlayers.size());
		response.addProperty("firstTimePlayers", firstTimePlayers);
		response.addProperty("returningPlayers", uniquePlayers.size() - firstTimePlayers);
		response.addProperty("sessionCount", rangeSessions.size());
		response.addProperty("totalPlaytimeMillis", totalPlaytimeMillis);
		response.addProperty("averageSessionMillis", averageSessionMillis);
		response.addProperty("medianSessionMillis", medianSessionMillis);
		response.addProperty("dailyPeak", peakConcurrency(
				history, Math.max(rangeStart, rangeEnd - DAY_MILLIS), rangeEnd, rangeEnd));
		response.addProperty("weeklyPeak", peakConcurrency(
				history, Math.max(rangeStart, rangeEnd - WEEK_MILLIS), rangeEnd, rangeEnd));
		response.add("live", liveCounts(serverId, userId, userIdsByGamePlayer));
		response.add("activity", activity(rangeSessions, rangeStart, rangeEnd, rangeEnd - rangeStart <= DAY_MILLIS));
		response.add("serverEngagement", serverEngagement(rangeSessions, rangeStart, rangeEnd, serverId));
		response.add("chatRelayVolume", chatRelayVolume(
				accounts.chatRelayVolume(rangeStart, rangeEnd, null), serverId));
		response.add("activePlayerState", userId == null ? JsonNull.INSTANCE : activePlayerState(userId, now));
		response.add("serverOptions", serverOptions());
		response.add("userOptions", userOptions);
		response.add("leaderboard", leaderboard(history, allUsers, rangeStart, rangeEnd, now));
		if (userId != null) {
			response.add("playerSessions", playerSessions(rangeSessions, rangeStart, rangeEnd, now));
		}
		return response;
	}

	JsonObject sessionGeography(String range, String serverId) throws SQLException {
		return sessionGeography(range, serverId, null, null);
	}

	JsonObject sessionGeography(String range, String serverId, String startDate, String endDate) throws SQLException {
		if (serverId != null && !accounts.isRegisteredServer(serverId)) {
			throw new IllegalArgumentException("Geography server is not registered");
		}
		long now = System.currentTimeMillis();
		StatisticsDateRange dateRange = StatisticsDateRange.resolve(range, startDate, endDate, now, "Geography");
		JsonObject response = new JsonObject();
		response.addProperty("range", dateRange.range());
		response.addProperty("rangeStart", dateRange.startMillis());
		response.addProperty("rangeEnd", dateRange.endMillis());
		if (serverId != null) {
			response.addProperty("serverId", serverId);
		}
		JsonArray locations = new JsonArray();
		for (PlayerSessionLocation location : accounts.playerSessionLocationsBetween(
				dateRange.startMillis(), dateRange.endMillis(), serverId)) {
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
			String serverFilter, UUID userFilter, Map<BaselineUserSubscription, UUID> userIdsByGamePlayer)
			throws SQLException {
		Map<String, Set<UUID>> playersByServer = new HashMap<>();
		Set<UUID> networkPlayers = new HashSet<>();
		for (BaselineOnlinePlayer player : server.onlinePlayers()) {
			if (serverFilter != null && !serverFilter.equals(player.serverId())) {
				continue;
			}
			UUID accountId = userIdsByGamePlayer.get(
					new BaselineUserSubscription(player.platform(), player.playerId()));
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

	private JsonObject activePlayerState(UUID userId, long now) throws SQLException {
		PlayerSession activeSession = accounts.playerSessionHistory(userId).stream()
				.filter(session -> session.endedAtMillis() == null)
				.findFirst().orElse(null);
		JsonObject state = new JsonObject();
		state.addProperty("active", activeSession != null);
		if (activeSession == null) {
			return state;
		}
		state.addProperty("serverId", activeSession.serverId());
		state.addProperty("serverName", accounts.serverDisplayNames()
				.getOrDefault(activeSession.serverId(), activeSession.serverId()));
		state.addProperty("startedAt", activeSession.startedAtMillis());
		state.addProperty("durationMillis", Math.max(0, now - activeSession.startedAtMillis()));
		return state;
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
		Long firstRecordedBucket = activePlayers.entrySet().stream()
				.filter(bucket -> !bucket.getValue().isEmpty()
						|| joins.getOrDefault(bucket.getKey(), 0L) > 0)
				.map(Map.Entry::getKey)
				.findFirst()
				.orElse(null);
		if (firstRecordedBucket == null) {
			return points;
		}
		long firstDisplayedBucket = Math.max(firstBucket, firstRecordedBucket - bucketMillis);
		for (Map.Entry<Long, Set<UUID>> bucket : activePlayers.entrySet()) {
			if (bucket.getKey() < firstDisplayedBucket) {
				continue;
			}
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

	private JsonArray leaderboard(
			List<PlayerSession> sessions, List<Account> accounts, long rangeStart, long rangeEnd, long now) {
		Map<UUID, long[]> totalsByUser = new HashMap<>();
		long effectiveEnd = Math.min(rangeEnd, now);
		for (PlayerSession session : sessions) {
			long playtimeMillis = durationInRange(session, rangeStart, effectiveEnd, now);
			if (playtimeMillis <= 0) {
				continue;
			}
			long[] totals = totalsByUser.computeIfAbsent(session.userId(), ignored -> new long[] { 0, 0, Long.MAX_VALUE });
			totals[0] += playtimeMillis;
			totals[1]++;
			totals[2] = Math.min(totals[2], Math.max(rangeStart, session.startedAtMillis()));
		}

		Map<UUID, Account> accountsById = new HashMap<>();
		for (Account account : accounts) {
			accountsById.put(account.id(), account);
		}
		List<Map.Entry<UUID, long[]>> orderedUsers = new ArrayList<>(totalsByUser.entrySet());
		orderedUsers.sort(Comparator.<Map.Entry<UUID, long[]>>comparingLong(entry -> entry.getValue()[0])
				.reversed()
				.thenComparing(entry -> userLabel(accountsById.get(entry.getKey())), String.CASE_INSENSITIVE_ORDER)
				.thenComparing(entry -> entry.getKey().toString()));

		JsonArray result = new JsonArray();
		for (Map.Entry<UUID, long[]> entry : orderedUsers) {
			Account account = accountsById.get(entry.getKey());
			if (account == null) {
				continue;
			}
			long totalPlaytimeMillis = entry.getValue()[0];
			long elapsedMillis = Math.max(1, effectiveEnd - entry.getValue()[2]);
			JsonObject player = new JsonObject();
			player.addProperty("nickname", userLabel(account));
			player.addProperty("totalPlaytimeMillis", totalPlaytimeMillis);
			player.addProperty("sessionCount", entry.getValue()[1]);
			player.addProperty("dailyAverageMillis", Math.round(totalPlaytimeMillis * (double) DAY_MILLIS / elapsedMillis));
			player.addProperty("dedicationPercent", totalPlaytimeMillis * 100.0 / elapsedMillis);
			result.add(player);
		}
		return result;
	}

	private JsonArray playerSessions(List<PlayerSession> sessions, long rangeStart, long rangeEnd, long now)
			throws SQLException {
		Map<String, String> serverNames = accounts.serverDisplayNames();
		JsonArray result = new JsonArray();
		sessions.stream()
				.sorted(Comparator.comparingLong(PlayerSession::startedAtMillis).reversed()
						.thenComparing(PlayerSession::serverId))
				.forEach(session -> {
					JsonObject playerSession = new JsonObject();
					playerSession.addProperty("serverId", session.serverId());
					playerSession.addProperty("serverName", serverNames.getOrDefault(
							session.serverId(), session.serverId()));
					playerSession.addProperty("startedAtMillis", session.startedAtMillis());
					if (session.endedAtMillis() == null) {
						playerSession.add("endedAtMillis", JsonNull.INSTANCE);
					} else {
						playerSession.addProperty("endedAtMillis", session.endedAtMillis());
					}
					playerSession.addProperty("durationMillis", durationInRange(session, rangeStart, rangeEnd, now));
					result.add(playerSession);
				});
		return result;
	}

	private JsonArray chatRelayVolume(List<ChatRelayVolume> volume, String serverFilter) throws SQLException {
		Map<String, long[]> totalsByServerAndPlatform = new TreeMap<>();
		Map<String, String> configuredServers = accounts.serverDisplayNames();
		for (ChatRelayVolume row : volume) {
			String serverId = row.serverId();
			if (serverId.endsWith(AccountService.IMAGE_SHARE_SERVER_ID_SUFFIX)) {
				String baseServerId = serverId.substring(0,
						serverId.length() - AccountService.IMAGE_SHARE_SERVER_ID_SUFFIX.length());
				if (!configuredServers.containsKey(serverId) && configuredServers.containsKey(baseServerId)) {
					serverId = baseServerId;
				}
			}
			if (serverFilter != null && !serverFilter.equals(serverId)) {
				continue;
			}
			long[] totals = totalsByServerAndPlatform.computeIfAbsent(
					serverId + "\u0000" + row.platform(), ignored -> new long[2]);
			totals[0] += row.messages();
			totals[1] += row.fanoutFailures();
		}
		JsonArray result = new JsonArray();
		totalsByServerAndPlatform.forEach((key, totals) -> {
			int separator = key.indexOf('\u0000');
			JsonObject item = new JsonObject();
			item.addProperty("serverId", key.substring(0, separator));
			item.addProperty("platform", key.substring(separator + 1));
			item.addProperty("messages", totals[0]);
			item.addProperty("fanoutFailures", totals[1]);
			result.add(item);
		});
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