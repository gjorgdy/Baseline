package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineServerStatus;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Supplies the live central-server operations required by admin and statistics services. */
interface CentralServerOperations {
	/** Returns display names for currently connected game servers, keyed by server ID. */
	Map<String, String> connectedServerNames();

	/** Returns the latest online-player snapshots across connected game servers. */
	List<BaselineOnlinePlayer> onlinePlayers();

	/** Returns rolling message and packet totals for the last hour and day. */
	default JsonObject relayTrafficStatistics() {
		return new JsonObject();
	}

	/** Returns recent player presence events and the rolling online-player trend for the Overview. */
	default JsonObject overviewActivity() {
		return new JsonObject();
	}

	/** Returns the latest status snapshot for a connected server, or null when it is offline. */
	BaselineServerStatus connectedServerStatus(String serverId);

	/** Returns the time of the most recently received heartbeat for a server, or null when none was received. */
	default Long lastHeartbeatAtMillis(String serverId) {
		return null;
	}

	/** Returns the configured Baseline channel used as the central global channel reference. */
	String adminGlobalChannel();

	/** Reports whether the central relay and optional admin panel are ready for operations. */
	boolean isReady();

	/** Sends an administrative chat message to a configured channel or connected server. */
	String executeAdminSay(String channelName, String message);

	/** Broadcasts an administrative event to a configured channel or connected server. */
	String executeAdminEvent(String type, String channelOrServer, String details);

	/** Registers a listener for sanitized relay-traffic events. */
	void addRelayTrafficListener(Consumer<JsonObject> listener);

	/** Removes a listener previously registered for relay-traffic events. */
	void removeRelayTrafficListener(Consumer<JsonObject> listener);
}