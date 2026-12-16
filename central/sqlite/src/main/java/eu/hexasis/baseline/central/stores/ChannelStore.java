package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.discord.AccountStore.ChannelMapping;
import eu.hexasis.baseline.discord.BaselineChannelReference;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ChannelStore {
	private final SqliteAccountRepository store;
	private final Connection connection;

	ChannelStore(SqliteAccountRepository store) {
		this.store = store;
		connection = store.connection();
	}

	List<Channel> list() throws SQLException {
		List<Channel> channels = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT server_id, channel_id, display_name FROM channels ORDER BY server_id, channel_id");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				channels.add(new Channel(result.getString("server_id"),
						result.getString("channel_id"), result.getString("display_name")));
			}
		}
		return List.copyOf(channels);
	}

	Channel find(String serverId, String channelId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT display_name FROM channels WHERE server_id IS ? AND channel_id = ?")) {
			statement.setString(1, serverId);
			statement.setString(2, channelId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? new Channel(serverId, channelId, result.getString("display_name")) : null;
			}
		}
	}

	void create(String serverId, String channelId, String displayName) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO channels(server_id, channel_id, display_name) VALUES (?, ?, ?)")) {
			statement.setString(1, serverId);
			statement.setString(2, channelId);
			statement.setString(3, displayName);
			statement.executeUpdate();
		}
	}

	boolean updateDisplayName(String serverId, String channelId, String displayName) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE channels SET display_name = ? WHERE server_id IS ? AND channel_id = ?")) {
			statement.setString(1, displayName);
			statement.setString(2, serverId);
			statement.setString(3, channelId);
			return statement.executeUpdate() != 0;
		}
	}

	boolean delete(String serverId, String channelId) throws SQLException {
		return store.inTransaction(() -> {
			try (PreparedStatement mapping = connection.prepareStatement(
					"DELETE FROM discord_channel_mappings WHERE server_id IS ? AND channel_id = ?");
					PreparedStatement channel = connection.prepareStatement(
							"DELETE FROM channels WHERE server_id IS ? AND channel_id = ?")) {
				mapping.setString(1, serverId);
				mapping.setString(2, channelId);
				mapping.executeUpdate();
				channel.setString(1, serverId);
				channel.setString(2, channelId);
				return channel.executeUpdate() != 0;
			}
		});
	}

	boolean linkDiscordChannel(
			String serverId, String channelId, String discordChannelId, String webhookId, String webhookToken)
			throws SQLException {
		return store.inTransaction(() -> {
			boolean replaced;
			try (PreparedStatement statement = connection.prepareStatement("""
					SELECT 1 FROM discord_channel_mappings
					WHERE (server_id IS ? AND channel_id = ?) OR discord_channel_id = ? OR webhook_id = ?
					LIMIT 1
					""")) {
				statement.setString(1, serverId);
				statement.setString(2, channelId);
				statement.setString(3, discordChannelId);
				statement.setString(4, webhookId);
				try (ResultSet result = statement.executeQuery()) {
					replaced = result.next();
				}
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					DELETE FROM discord_channel_mappings
					WHERE (server_id IS ? AND channel_id = ?) OR discord_channel_id = ? OR webhook_id = ?
					""")) {
				statement.setString(1, serverId);
				statement.setString(2, channelId);
				statement.setString(3, discordChannelId);
				statement.setString(4, webhookId);
				statement.executeUpdate();
			}
			try (PreparedStatement statement = connection.prepareStatement("""
					INSERT INTO discord_channel_mappings(
						server_id, channel_id, discord_channel_id, webhook_id, webhook_token)
					VALUES (?, ?, ?, ?, ?)
					""")) {
				statement.setString(1, serverId);
				statement.setString(2, channelId);
				statement.setString(3, discordChannelId);
				statement.setString(4, webhookId);
				statement.setString(5, webhookToken);
				statement.executeUpdate();
			}
			return replaced;
		});
	}

	boolean unlinkDiscordChannel(String serverId, String channelId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"DELETE FROM discord_channel_mappings WHERE server_id IS ? AND channel_id = ?")) {
			statement.setString(1, serverId);
			statement.setString(2, channelId);
			return statement.executeUpdate() != 0;
		}
	}

	Map<String, ChannelMapping> discordChannelMappings() throws SQLException {
		Map<String, ChannelMapping> mappings = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT server_id, channel_id, discord_channel_id, webhook_id, webhook_token
				FROM discord_channel_mappings ORDER BY server_id, channel_id
				""");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				String serverId = result.getString("server_id");
				String channelId = result.getString("channel_id");
				String reference = new BaselineChannelReference(serverId, channelId).format();
				mappings.put(reference, new ChannelMapping(
						result.getString("discord_channel_id"),
						result.getString("webhook_id"), result.getString("webhook_token")));
			}
		}
		return Map.copyOf(mappings);
	}
}