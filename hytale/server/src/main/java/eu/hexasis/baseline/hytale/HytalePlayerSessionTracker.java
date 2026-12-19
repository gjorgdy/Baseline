package eu.hexasis.baseline.hytale;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class HytalePlayerSessionTracker {
	private final Set<UUID> connectedPlayers = ConcurrentHashMap.newKeySet();

	void markConnected(UUID playerId) {
		connectedPlayers.add(playerId);
	}

	boolean markDisconnected(UUID playerId) {
		return connectedPlayers.remove(playerId);
	}
}