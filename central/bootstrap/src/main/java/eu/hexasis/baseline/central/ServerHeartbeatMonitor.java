package eu.hexasis.baseline.central;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class ServerHeartbeatMonitor {
	private static final long OFFLINE_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(1);

	private final Map<String, Long> lastHeartbeatAtMillis = new HashMap<>();
	private final Map<String, Long> offlineDetectionStartAtMillis = new HashMap<>();
	private final Map<String, String> serverNames = new HashMap<>();
	private final Set<String> offlineNotifiedServerIds = new HashSet<>();

	synchronized void recordServerRegistration(String serverId, String serverName, long registeredAtMillis) {
		serverNames.put(serverId, serverName);
		offlineDetectionStartAtMillis.putIfAbsent(serverId, registeredAtMillis);
	}

	synchronized void recordHeartbeat(String serverId, String serverName, long heartbeatAtMillis) {
		lastHeartbeatAtMillis.put(serverId, heartbeatAtMillis);
		offlineDetectionStartAtMillis.put(serverId, heartbeatAtMillis);
		serverNames.put(serverId, serverName);
		offlineNotifiedServerIds.remove(serverId);
	}

	synchronized Long lastHeartbeatAtMillis(String serverId) {
		return lastHeartbeatAtMillis.get(serverId);
	}

	synchronized List<Map.Entry<String, String>> claimOfflineServers(long currentTimeMillis) {
		List<Map.Entry<String, String>> offlineServers = new ArrayList<>();
		for (Map.Entry<String, Long> heartbeat : offlineDetectionStartAtMillis.entrySet()) {
			if (currentTimeMillis >= heartbeat.getValue()
					&& currentTimeMillis - heartbeat.getValue() >= OFFLINE_TIMEOUT_MILLIS
					&& offlineNotifiedServerIds.add(heartbeat.getKey())) {
				offlineServers.add(Map.entry(
						heartbeat.getKey(), serverNames.getOrDefault(heartbeat.getKey(), heartbeat.getKey())));
			}
		}
		return List.copyOf(offlineServers);
	}
}