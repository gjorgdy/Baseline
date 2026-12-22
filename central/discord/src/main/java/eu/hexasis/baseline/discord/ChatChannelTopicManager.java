package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineServerStatus;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

final class ChatChannelTopicManager implements AutoCloseable {
	private static final Duration DEFAULT_REFRESH_INTERVAL = Duration.ofMinutes(1);
	private static final int MAX_TOPIC_LENGTH = 1_024;
	private static final String TOPIC_DIVIDER = "⠀⠀|⠀⠀";

	private final AccountStore accounts;
	private final Warnings warnings;
	private final Guild guild;
	private final String globalChannel;
	private final Duration refreshInterval;
	private final Map<String, Map<String, TextChannel>> channelsByServer = new HashMap<>();
	private final Map<String, ServerStatus> statuses = new HashMap<>();
	private final Map<String, TopicState> topicStates = new HashMap<>();
	private final Set<String> warnedTopicPermissionChannels = new HashSet<>();
	private ScheduledExecutorService refresher;

	ChatChannelTopicManager(AccountStore accounts, Warnings warnings, Guild guild, String globalChannel) {
		this(accounts, warnings, guild, globalChannel, DEFAULT_REFRESH_INTERVAL);
	}

	ChatChannelTopicManager(AccountStore accounts, Warnings warnings, Guild guild, String globalChannel,
			Duration refreshInterval) {
		this.accounts = Objects.requireNonNull(accounts);
		this.warnings = Objects.requireNonNull(warnings);
		this.guild = Objects.requireNonNull(guild);
		this.globalChannel = globalChannel;
		if (refreshInterval == null || refreshInterval.isZero() || refreshInterval.isNegative()
				|| refreshInterval.toMillis() == 0) {
			throw new IllegalArgumentException("Topic refresh interval must be at least one millisecond");
		}
		this.refreshInterval = refreshInterval;
	}

	synchronized void start() {
		if (refresher != null) {
			return;
		}
		synchronizeSafely();
		refresher = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "baseline-discord-chat-topic-refresh");
			thread.setDaemon(true);
			return thread;
		});
		long intervalMillis = refreshInterval.toMillis();
		refresher.scheduleWithFixedDelay(this::synchronizeSafely,
				intervalMillis, intervalMillis, TimeUnit.MILLISECONDS);
	}

	private void synchronizeSafely() {
		try {
			synchronize();
		} catch (RuntimeException failure) {
			warnings.warn("Could not refresh mapped Discord chat topics: " + failure.getMessage());
		}
	}

	synchronized void synchronize() {
		try {
			Map<String, String> registeredServerNames = accounts.serverDisplayNames();
			Map<String, AccountStore.ChannelMapping> discordMappings = accounts.discordChannelMappings();
			statuses.keySet().retainAll(registeredServerNames.keySet());
			long offlineSinceMillis = System.currentTimeMillis();
			registeredServerNames.keySet().forEach(serverId ->
					statuses.putIfAbsent(serverId, ServerStatus.offline(offlineSinceMillis)));

			Map<String, Map<String, TextChannel>> refreshedChannels = new HashMap<>();
			for (var mapping : discordMappings.entrySet()) {
				BaselineChannelReference reference;
				try {
					reference = BaselineChannelReference.parse(
							mapping.getKey(), globalChannel, accounts.globalServerId());
				} catch (IllegalArgumentException failure) {
					warnings.warn("Could not update the topic for invalid Baseline channel mapping "
							+ mapping.getKey() + ": " + failure.getMessage());
					continue;
				}
				if (reference.serverId() == null) {
					continue;
				}
				TextChannel channel = guild.getTextChannelById(mapping.getValue().channelId());
				if (channel != null) {
					refreshedChannels.computeIfAbsent(reference.serverId(), ignored -> new LinkedHashMap<>())
							.putIfAbsent(channel.getId(), channel);
				}
			}
			channelsByServer.clear();
			channelsByServer.putAll(refreshedChannels);
			statuses.forEach(this::updateMappedChannels);
		} catch (SQLException failure) {
			throw new IllegalStateException("Could not load mapped Discord chat channels", failure);
		}
	}

	synchronized void update(BaselineServerStatus status) {
		List<String> playerNames = status.players().stream()
				.map(BaselineServerStatus.Player::username)
				.filter(Objects::nonNull)
				.distinct()
				.toList();
		statuses.put(status.serverId(), ServerStatus.online(playerNames, System.currentTimeMillis()));
		updateMappedChannels(status.serverId(), statuses.get(status.serverId()));
	}

	synchronized void markOnline(String serverId) {
		ServerStatus status = ServerStatus.online(List.of(), System.currentTimeMillis());
		statuses.put(serverId, status);
		updateMappedChannels(serverId, status);
	}

	synchronized void markOffline(String serverId, Long lastOnlineAtMillis) {
		ServerStatus previous = statuses.get(serverId);
		long offlineTimestamp = lastOnlineAtMillis != null
				? lastOnlineAtMillis
				: previous == null ? System.currentTimeMillis() : previous.lastOnlineAtMillis();
		ServerStatus status = ServerStatus.offline(offlineTimestamp);
		statuses.put(serverId, status);
		updateMappedChannels(serverId, status);
	}

	private void updateMappedChannels(String serverId, ServerStatus status) {
		for (TextChannel channel : channelsByServer.getOrDefault(serverId, Map.of()).values()) {
			updateTopic(channel, serverId, topicStatus(status, System.currentTimeMillis()));
		}
	}

	private void updateTopic(TextChannel channel, String serverId, String status) {
		String channelId = channel.getId();
		Member selfMember = guild.getSelfMember();
		if (selfMember == null || !selfMember.hasPermission(channel, Permission.MANAGE_CHANNEL)) {
			if (warnedTopicPermissionChannels.add(channelId)) {
				warnings.warn("Discord bot lacks Manage Channels permission for mapped channel " + channelId
						+ "; its topic cannot be updated.");
			}
			return;
		}
		warnedTopicPermissionChannels.remove(channelId);
		String currentTopic = channel.getTopic();
		TopicState topicState = topicStates.get(channelId);
		if (topicState == null) {
			topicState = new TopicState(topicBase(currentTopic), null);
		} else if (!Objects.equals(currentTopic, topicState.lastRequestedTopic())) {
			String actualBase = topicBase(currentTopic);
			if (!actualBase.equals(topicState.baseTopic())) {
				topicState = new TopicState(actualBase, null);
			}
		}

		String updatedTopic = formatTopicWithBase(topicState.baseTopic(), status);
		if (updatedTopic.equals(currentTopic) || updatedTopic.equals(topicState.lastRequestedTopic())) {
			topicStates.put(channelId, new TopicState(topicState.baseTopic(), updatedTopic));
			return;
		}

		TopicState requestedState = new TopicState(topicState.baseTopic(), updatedTopic);
		topicStates.put(channelId, requestedState);
		try {
			channel.getManager().setTopic(updatedTopic).queue(
					ignored -> handleTopicUpdateSuccess(channel, serverId, updatedTopic), failure -> {
				synchronized (ChatChannelTopicManager.this) {
					TopicState latestState = topicStates.get(channelId);
					if (latestState != null && updatedTopic.equals(latestState.lastRequestedTopic())) {
						topicStates.put(channelId, new TopicState(latestState.baseTopic(), null));
					}
				}
				warnings.warnDiscordFailure("update the chat topic for server " + serverId, failure);
			});
		} catch (RuntimeException failure) {
			topicStates.put(channelId, new TopicState(requestedState.baseTopic(), null));
			warnings.warnDiscordFailure("update the chat topic for server " + serverId, failure);
		}
	}

	private void handleTopicUpdateSuccess(TextChannel channel, String serverId, String completedTopic) {
		synchronized (this) {
			String channelId = channel.getId();
			TopicState latestState = topicStates.get(channelId);
			ServerStatus latestStatus = statuses.get(serverId);
			if (latestState == null || latestStatus == null
					|| !channelsByServer.getOrDefault(serverId, Map.of()).containsKey(channelId)
					|| completedTopic.equals(latestState.lastRequestedTopic())) {
				return;
			}
			topicStates.put(channelId, new TopicState(latestState.baseTopic(), null));
			updateTopic(channel, serverId, topicStatus(latestStatus, System.currentTimeMillis()));
		}
	}

	private static String topicStatus(ServerStatus status, long nowMillis) {
		if (!status.online()) {
			return "Server was last online " + formatTimespanAgo(status.lastOnlineAtMillis(), nowMillis);
		}
		return status.playerNames().isEmpty()
				? "The server is sleeping"
				: "Online: " + String.join(", ", status.playerNames());
	}

	static String formatTopic(String currentTopic, String status) {
		return formatTopicWithBase(topicBase(currentTopic), status);
	}

	private static String formatTopicWithBase(String baseTopic, String status) {
		String divider = baseTopic.isEmpty() ? TOPIC_DIVIDER : " " + TOPIC_DIVIDER;
		int availableStatusLength = MAX_TOPIC_LENGTH - baseTopic.length() - divider.length();
		if (availableStatusLength < 1) {
			baseTopic = baseTopic.substring(0, Math.max(0, MAX_TOPIC_LENGTH - divider.length() - 1));
			divider = baseTopic.isEmpty() ? TOPIC_DIVIDER : " " + TOPIC_DIVIDER;
			availableStatusLength = MAX_TOPIC_LENGTH - baseTopic.length() - divider.length();
		}
		String shortenedStatus = status.length() <= availableStatusLength
				? status
				: status.substring(0, Math.max(0, availableStatusLength - 1)) + "…";
		return baseTopic + divider + shortenedStatus;
	}

	static String formatTimespanAgo(long lastOnlineAtMillis, long nowMillis) {
		long elapsedMillis = nowMillis <= lastOnlineAtMillis ? 0 : nowMillis - lastOnlineAtMillis;
		long elapsedMinutes = TimeUnit.MILLISECONDS.toMinutes(elapsedMillis);
		if (elapsedMinutes < 1) {
			return "less than a minute ago";
		}
		if (elapsedMinutes < 60) {
			return elapsedMinutes + " minute" + (elapsedMinutes == 1 ? "" : "s") + " ago";
		}
		long elapsedHours = elapsedMinutes / 60;
		if (elapsedHours < 24) {
			return elapsedHours + " hour" + (elapsedHours == 1 ? "" : "s") + " ago";
		}
		long elapsedDays = elapsedHours / 24;
		return elapsedDays + " day" + (elapsedDays == 1 ? "" : "s") + " ago";
	}

	private static String topicBase(String topic) {
		if (topic == null) {
			return "";
		}
		int dividerIndex = topic.indexOf('|');
		String baseTopic = dividerIndex < 0 ? topic : topic.substring(0, dividerIndex);
		int endIndex = baseTopic.length();
		while (endIndex > 0) {
			char lastCharacter = baseTopic.charAt(endIndex - 1);
			if (!Character.isWhitespace(lastCharacter) && lastCharacter != '\u2800') {
				break;
			}
			endIndex--;
		}
		return baseTopic.substring(0, endIndex);
	}

	@Override
	public synchronized void close() {
		if (refresher != null) {
			refresher.shutdownNow();
			refresher = null;
		}
	}

	private record ServerStatus(boolean online, List<String> playerNames, long lastOnlineAtMillis) {
		private ServerStatus {
			playerNames = List.copyOf(playerNames);
		}

		private static ServerStatus online(List<String> playerNames, long lastOnlineAtMillis) {
			return new ServerStatus(true, playerNames, lastOnlineAtMillis);
		}

		private static ServerStatus offline(long lastOnlineAtMillis) {
			return new ServerStatus(false, List.of(), lastOnlineAtMillis);
		}
	}

	private record TopicState(String baseTopic, String lastRequestedTopic) {
	}
}