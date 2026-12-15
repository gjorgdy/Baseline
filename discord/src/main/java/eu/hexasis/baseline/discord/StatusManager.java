package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;

import java.time.Duration;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

final class StatusManager implements AutoCloseable {
	private static final Duration DEFAULT_RECONCILIATION_INTERVAL = Duration.ofMinutes(1);
	private final AccountStore accounts;
	private final Warnings warnings;
	private final Guild guild;
	private final Category category;
	private final Duration reconciliationInterval;
	private final Map<String, VoiceChannel> channels = new HashMap<>();
	private final Map<String, String> registeredServerNames = new HashMap<>();
	private final Map<String, Status> statuses = new HashMap<>();
	private ScheduledExecutorService reconciler;

	StatusManager(AccountStore accounts, Warnings warnings, Guild guild, Category category) {
		this(accounts, warnings, guild, category, DEFAULT_RECONCILIATION_INTERVAL);
	}

	StatusManager(AccountStore accounts, Warnings warnings, Guild guild, Category category,
			Duration reconciliationInterval) {
		this.accounts = accounts;
		this.warnings = warnings;
		this.guild = guild;
		this.category = category;
		if (reconciliationInterval == null || reconciliationInterval.isZero()
				|| reconciliationInterval.isNegative() || reconciliationInterval.toMillis() == 0) {
			throw new IllegalArgumentException("Status reconciliation interval must be at least one millisecond");
		}
		this.reconciliationInterval = reconciliationInterval;
	}

	synchronized void start() {
		synchronize();
		if (reconciler != null) {
			return;
		}
		reconciler = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "baseline-discord-status-reconcile");
			thread.setDaemon(true);
			return thread;
		});
		long intervalMillis = reconciliationInterval.toMillis();
		reconciler.scheduleWithFixedDelay(
				this::synchronizeSafely, intervalMillis, intervalMillis, TimeUnit.MILLISECONDS);
	}

	private void synchronizeSafely() {
		try {
			synchronize();
		} catch (RuntimeException failure) {
			warnings.warn("Could not reconcile Discord status channels: " + failure.getMessage());
		}
	}

	synchronized void synchronize() {
		try {
			Map<String, String> serverNames = accounts.serverDisplayNames();
			Map<String, String> mappings = accounts.discordStatusChannels();
			registeredServerNames.clear();
			registeredServerNames.putAll(serverNames);
			Set<String> trackedChannelIds = new HashSet<>();
			for (var mapping : mappings.entrySet()) {
				VoiceChannel channel = guild.getVoiceChannelById(mapping.getValue());
				if (!serverNames.containsKey(mapping.getKey())) {
					if (channel != null && category.getId().equals(channel.getParentCategoryId())) {
						deleteChannel(channel);
						trackedChannelIds.add(channel.getId());
					}
					accounts.removeDiscordStatusChannel(mapping.getKey());
					channels.remove(mapping.getKey());
					statuses.remove(mapping.getKey());
					continue;
				}
				if (channel != null && category.getId().equals(channel.getParentCategoryId())) {
					channels.put(mapping.getKey(), channel);
					trackedChannelIds.add(channel.getId());
				} else {
					channels.remove(mapping.getKey());
				}
			}
			for (String serverId : new HashSet<>(channels.keySet())) {
				if (!serverNames.containsKey(serverId)) {
					VoiceChannel channel = channels.remove(serverId);
					if (channel != null && category.getId().equals(channel.getParentCategoryId())
							&& !trackedChannelIds.contains(channel.getId())) {
						deleteChannel(channel);
						trackedChannelIds.add(channel.getId());
					}
					statuses.remove(serverId);
				}
			}
			for (var channel : category.getVoiceChannels()) {
				if (!trackedChannelIds.contains(channel.getId()) && isStatusChannel(channel.getName())) {
					deleteChannel(channel);
				}
			}
			for (var server : serverNames.entrySet()) {
				Status status = statuses.getOrDefault(server.getKey(), Status.offline(server.getValue()))
						.withName(server.getValue());
				statuses.put(server.getKey(), status);
				updateChannel(server.getKey(), status);
			}
		} catch (java.sql.SQLException e) {
			throw new IllegalStateException("Could not load registered servers for Discord status channels", e);
		}
	}

	private void deleteChannel(VoiceChannel channel) {
		channel.delete().queue(ignored -> { }, failure ->
				warnings.warnDiscordFailure("remove an orphaned status channel " + channel.getName(), failure));
	}

	private static boolean isStatusChannel(String name) {
		return name.startsWith("🟢﹒") || name.startsWith("🔴﹒");
	}

	synchronized void update(String serverId, String serverName, long uptimeSeconds, int onlinePlayers,
			int maxPlayers) {
		Status status = new Status(State.ONLINE, registeredServerName(serverId, serverName), uptimeSeconds,
				onlinePlayers, maxPlayers);
		statuses.put(serverId, status);
		updateChannel(serverId, status);
	}

	synchronized void markOnline(String serverId, String serverName) {
		Status status = new Status(State.CONNECTING, registeredServerName(serverId, serverName), 0, 0, 0);
		statuses.put(serverId, status);
		updateChannel(serverId, status);
	}

	synchronized void markOffline(String serverId, String serverName) {
		Status previous = statuses.get(serverId);
		String displayName = previous == null
				? registeredServerName(serverId, serverName) : previous.serverName();
		Status status = Status.offline(displayName);
		statuses.put(serverId, status);
		updateChannel(serverId, status);
	}

	private String registeredServerName(String serverId, String fallbackName) {
		return registeredServerNames.getOrDefault(serverId, fallbackName);
	}

	@Override
	public synchronized void close() {
		if (reconciler != null) {
			reconciler.shutdownNow();
			reconciler = null;
		}
	}

	private void updateChannel(String serverId, Status status) {
		VoiceChannel channel = channels.get(serverId);
		if (channel == null) {
			channel = createChannel(serverId, status.serverName());
			if (channel == null) {
				return;
			}
			channels.put(serverId, channel);
		}
		String name = channelName(status);
		if (!channel.getName().equals(name) || status.state() == State.OFFLINE) {
			channel.getManager().setName(name).queue(ignored -> { }, failure ->
					warnings.warnDiscordFailure("rename the status channel for " + status.serverName(), failure));
		}
		String voiceStatus = channelStatus(status);
		if (!voiceStatus.equals(channel.getStatus())) {
			channel.modifyStatus(voiceStatus).queue(ignored -> { }, failure ->
					warnings.warnDiscordFailure("update the voice status for " + status.serverName(), failure));
		}
	}

	private VoiceChannel createChannel(String serverId, String serverName) {
		try {
			VoiceChannel channel = guild.createVoiceChannel(channelName(Status.offline(serverName)))
					.setParent(category)
					.addPermissionOverride(guild.getPublicRole(), null, EnumSet.of(Permission.VOICE_CONNECT))
					.complete();
			channels.put(serverId, channel);
			accounts.setDiscordStatusChannel(serverId, channel.getId());
			return channel;
		} catch (java.sql.SQLException e) {
			warnings.warnDiscordFailure("save the status channel mapping for " + serverName, e);
			return channels.get(serverId);
		} catch (RuntimeException e) {
			warnings.warnDiscordFailure("create a status voice channel for " + serverName, e);
			return null;
		}
	}

	private static String channelName(Status status) {
		String prefix = status.state() == State.OFFLINE ? "🔴﹒" : "🟢﹒";
		int allowedNameLength = 100 - prefix.length();
		String name = status.serverName();
		if (name.length() > allowedNameLength) {
			name = name.substring(0, Math.max(1, allowedNameLength));
		}
		return prefix + name;
	}

	private static String channelStatus(Status status) {
		if (status.state() == State.OFFLINE) {
			return "Offline";
		}
		if (status.state() == State.CONNECTING) {
			return "Connecting";
		}
		return "Up for " + formatUptime(status.uptimeSeconds())
				+ " · " + status.onlinePlayers() + " / " + status.maxPlayers();
	}

	private static String formatUptime(long uptimeSeconds) {
		if (uptimeSeconds < 60) {
			return "< 1 minute";
		}
		long value;
		String unit;
		if (uptimeSeconds >= 86_400) {
			value = uptimeSeconds / 86_400;
			unit = "day";
		} else if (uptimeSeconds >= 3_600) {
			value = uptimeSeconds / 3_600;
			unit = "hour";
		} else {
			value = uptimeSeconds / 60;
			unit = "minute";
		}
		return value + " " + unit + (value == 1 ? "" : "s");
	}

	private enum State {
		OFFLINE,
		CONNECTING,
		ONLINE
	}

	private record Status(State state, String serverName, long uptimeSeconds, int onlinePlayers, int maxPlayers) {
		private static Status offline(String serverName) {
			return new Status(State.OFFLINE, serverName, 0, 0, 0);
		}

		private Status withName(String name) {
			return new Status(state, name, uptimeSeconds, onlinePlayers, maxPlayers);
		}
	}
}
