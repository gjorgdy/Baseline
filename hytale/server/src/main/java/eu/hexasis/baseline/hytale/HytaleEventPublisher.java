package eu.hexasis.baseline.hytale;

import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.nickname.Registry;

import java.util.UUID;

final class HytaleEventPublisher {
	private HytaleEventPublisher() {
	}

	static RelayConnection.SendResult sendPlayerJoined(
			RelayConnection connection, int color, UUID playerId, String username) {
		return connection.sendEvent(
				color, "Player joined", null, null, playerJoinedMessage(playerId, username));
	}

	static String playerJoinedMessage(UUID playerId, String username) {
		return Registry.displayNameFor(playerId, username) + " joined the server";
	}

	static RelayConnection.SendResult sendPlayerLeft(
			RelayConnection connection, int color, UUID playerId, String username) {
		return connection.sendEvent(
				color, "Player left", null, null, playerLeftMessage(playerId, username));
	}

	static String playerLeftMessage(UUID playerId, String username) {
		return Registry.displayNameFor(playerId, username) + " left the server";
	}

	static RelayConnection.SendResult sendPlayerDied(
			RelayConnection connection, int color, UUID playerId, String username, String deathMessage) {
		String playerName = Registry.displayNameFor(playerId, username);
		return connection.sendEvent(color, "Player died", null, null,
				playerDiedMessage(playerId, username, deathMessage), playerName,
				Registry.roleColorValueFor(playerId));
	}

	static String playerDiedMessage(UUID playerId, String username, String deathMessage) {
		if (deathMessage != null && !deathMessage.isBlank()) {
			return deathMessage;
		}
		return Registry.displayNameFor(playerId, username) + " died";
	}

	static RelayConnection.SendResult sendDimensionChanged(
			RelayConnection connection, int color, UUID playerId, String username, String dimensionName) {
		String playerName = Registry.displayNameFor(playerId, username);
		return connection.sendEvent(color, "Dimension changed", null, null,
				dimensionChangedMessage(playerId, username, dimensionName), playerName,
				Registry.roleColorValueFor(playerId));
	}

	static String dimensionChangedMessage(UUID playerId, String username, String dimensionName) {
		return Registry.displayNameFor(playerId, username) + " changed dimension to " + dimensionName;
	}
}