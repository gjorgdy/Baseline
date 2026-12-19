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
			RelayConnection connection, int color, String playerName) {
		return connection.sendEvent(
				color, "Player left", null, null, playerName + " left the server");
	}
}