package eu.hexasis.baseline.hytale;

import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.nickname.Registry;

import java.util.UUID;

final class HytaleEventPublisher {
	static final int DIMENSION_CHANGED_COLOR = 0xADFF2F;

	private HytaleEventPublisher() {
	}

	static RelayConnection.SendResult sendPlayerJoined(
			RelayConnection connection, int color, UUID playerId, String username) {
		return connection.sendEvent(
				color, "Player joined", playerAvatarUrl(playerId), null, playerJoinedMessage(playerId, username));
	}

	static String playerJoinedMessage(UUID playerId, String username) {
		return Registry.displayNameFor(playerId, username) + " joined the server";
	}

	static RelayConnection.SendResult sendPlayerLeft(
			RelayConnection connection, int color, UUID playerId, String username) {
		return connection.sendEvent(
				color, "Player left", playerAvatarUrl(playerId), null, playerLeftMessage(playerId, username));
	}

	static String playerAvatarUrl(UUID playerId) {
		return "https://api.hytl.skin/headshot/" + playerId;
	}

	static String playerLeftMessage(UUID playerId, String username) {
		return Registry.displayNameFor(playerId, username) + " left the server";
	}

	static RelayConnection.SendResult sendPlayerDied(
			RelayConnection connection, int color, UUID playerId, String username, String deathMessage) {
		String playerName = Registry.displayNameFor(playerId, username);
		return connection.sendEvent(color, "Player died", playerAvatarUrl(playerId), null,
				playerDiedMessage(playerId, username, deathMessage), playerName,
				Registry.roleColorValueFor(playerId));
	}

	static String playerDiedMessage(UUID playerId, String username, String deathMessage) {
		String playerName = Registry.displayNameFor(playerId, username);
		if (deathMessage != null && !deathMessage.isBlank()) {
			return HytaleDeathMessageFormatter.format(playerName, deathMessage);
		}
		return playerName + " died";
	}

	static RelayConnection.SendResult sendDimensionChanged(
			RelayConnection connection, UUID playerId, String username, String dimensionName) {
		String playerName = Registry.displayNameFor(playerId, username);
		return connection.sendEvent(DIMENSION_CHANGED_COLOR, "Dimension changed", playerAvatarUrl(playerId), null,
				dimensionChangedMessage(playerId, username, dimensionName), playerName,
				Registry.roleColorValueFor(playerId));
	}

	static String worldEntryMessage(boolean changedDimension, UUID playerId, String username, String dimensionName) {
		return changedDimension
				? dimensionChangedMessage(playerId, username, dimensionName)
				: playerJoinedMessage(playerId, username);
	}

	static String dimensionChangedMessage(UUID playerId, String username, String dimensionName) {
		return Registry.displayNameFor(playerId, username) + " changed dimension to " + dimensionName;
	}
}