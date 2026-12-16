package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.discord.BaselineChannelReference;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

final class ChannelRegistryService {
	private static final int MAX_DISPLAY_NAME_LENGTH = 257;

	private final AccountRepository store;

	ChannelRegistryService(AccountRepository store) {
		this.store = store;
	}

	List<Channel> list() throws SQLException {
		return store.channels();
	}

	Channel create(String serverId, String channelId, String displayName) throws SQLException {
		BaselineChannelReference reference = validateReference(serverId, channelId);
		if (reference.serverId() != null && !store.serverExists(reference.serverId())) {
			throw new IllegalArgumentException("Server is not registered: " + reference.serverId());
		}
		if (store.channel(reference.serverId(), reference.channelId()) != null) {
			throw new IllegalArgumentException("Channel is already registered: " + reference.format());
		}
		String resolvedDisplayName = displayName == null || displayName.isBlank()
				? defaultDisplayName(serverName(reference.serverId()), reference.channelId())
				: displayName;
		AccountService.validateDisplayName(resolvedDisplayName, "Channel", MAX_DISPLAY_NAME_LENGTH);
		store.createChannel(reference.serverId(), reference.channelId(), resolvedDisplayName);
		return new Channel(reference.serverId(), reference.channelId(), resolvedDisplayName);
	}

	Channel ensure(String serverId, String channelId, String displayName) throws SQLException {
		BaselineChannelReference reference = validateReference(serverId, channelId);
		Channel existing = store.channel(reference.serverId(), reference.channelId());
		if (existing != null) {
			if (displayName != null && !displayName.isBlank()) {
				AccountService.validateDisplayName(displayName, "Channel", MAX_DISPLAY_NAME_LENGTH);
				store.updateChannelDisplayName(reference.serverId(), reference.channelId(), displayName);
				return new Channel(reference.serverId(), reference.channelId(), displayName);
			}
			return existing;
		}
		return create(reference.serverId(), reference.channelId(), displayName);
	}

	void updateDisplayName(String serverId, String channelId, String displayName) throws SQLException {
		BaselineChannelReference reference = validateReference(serverId, channelId);
		AccountService.validateDisplayName(displayName, "Channel", MAX_DISPLAY_NAME_LENGTH);
		if (!store.updateChannelDisplayName(reference.serverId(), reference.channelId(), displayName)) {
			throw new IllegalArgumentException("Channel is not registered: " + reference.format());
		}
	}

	boolean delete(String serverId, String channelId) throws SQLException {
		BaselineChannelReference reference = validateReference(serverId, channelId);
		return store.deleteChannel(reference.serverId(), reference.channelId());
	}

	boolean linkDiscordChannel(String serverId, String channelId, String displayName,
			String discordChannelId, String webhookId, String webhookToken) throws SQLException {
		ensure(serverId, channelId, displayName);
		return store.linkDiscordChannel(serverId, channelId, discordChannelId, webhookId, webhookToken);
	}

	boolean unlinkDiscordChannel(String serverId, String channelId) throws SQLException {
		BaselineChannelReference reference = validateReference(serverId, channelId);
		return store.unlinkDiscordChannel(reference.serverId(), reference.channelId());
	}

	List<BaselineChannelReference> references() throws SQLException {
		return store.channels().stream()
				.map(channel -> new BaselineChannelReference(channel.serverId(), channel.channelId()))
				.toList();
	}

	private String serverName(String serverId) throws SQLException {
		return serverId == null ? "Global" : store.serverDisplayName(serverId);
	}

	private static BaselineChannelReference validateReference(String serverId, String channelId) {
		return new BaselineChannelReference(serverId, channelId);
	}

	static String defaultDisplayName(String serverName, String channelId) {
		String formattedChannel = channelId.replace('_', ' ');
		formattedChannel = formattedChannel.substring(0, 1).toUpperCase(Locale.ROOT) + formattedChannel.substring(1);
		return serverName + " " + formattedChannel;
	}
}