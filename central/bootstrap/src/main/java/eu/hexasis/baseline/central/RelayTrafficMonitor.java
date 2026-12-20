package eu.hexasis.baseline.central;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Publishes a sanitized view of relay frames to active local admin-panel listeners. */
final class RelayTrafficMonitor {
	private final CopyOnWriteArrayList<Consumer<JsonObject>> listeners = new CopyOnWriteArrayList<>();
	private final AtomicLong eventSequence = new AtomicLong();
	private final RelayTrafficMetrics metrics;

	RelayTrafficMonitor() {
		this(Clock.systemUTC());
	}

	RelayTrafficMonitor(Clock clock) {
		metrics = new RelayTrafficMetrics(clock);
	}

	void addListener(Consumer<JsonObject> listener) {
		listeners.addIfAbsent(listener);
	}

	void removeListener(Consumer<JsonObject> listener) {
		listeners.remove(listener);
	}

	void record(String direction, String source, String frameJson) {
		if (listeners.isEmpty()) {
			metrics.record(direction, null);
			return;
		}
		try {
			JsonObject frame = JsonParser.parseString(frameJson).getAsJsonObject();
			JsonElement type = frame.get("type");
			JsonElement data = frame.get("data");
			record(direction, source, type == null ? "UNKNOWN" : type.getAsString(), data);
		} catch (RuntimeException ignored) {
			metrics.record(direction, null);
			// Traffic inspection must never change relay behavior for malformed frames.
		}
	}

	void record(String direction, String source, String type, JsonElement data) {
		metrics.record(direction, type);
		if (listeners.isEmpty()) {
			return;
		}
		JsonElement safeData = data == null ? JsonNull.INSTANCE : data.deepCopy();
		redactSensitiveFields(safeData);
		JsonObject event = new JsonObject();
		event.addProperty("id", eventSequence.incrementAndGet());
		event.addProperty("timestamp", Instant.now().toString());
		event.addProperty("direction", direction);
		event.addProperty("source", source);
		event.addProperty("type", type);
		event.add("data", safeData);
		for (Consumer<JsonObject> listener : listeners) {
			try {
				listener.accept(event.deepCopy());
			} catch (RuntimeException ignored) {
				// A disconnected admin client must not interrupt relay message processing.
			}
		}
	}

	JsonObject statistics() {
		return metrics.statistics();
	}

	private static void redactSensitiveFields(JsonElement element) {
		if (element == null || element.isJsonNull()) {
			return;
		}
		if (element.isJsonObject()) {
			JsonObject object = element.getAsJsonObject();
			for (String key : new ArrayList<>(object.keySet())) {
				String normalizedKey = key.toLowerCase(Locale.ROOT);
				if (normalizedKey.contains("token") || normalizedKey.contains("password")
						|| normalizedKey.contains("secret") || normalizedKey.contains("authorization")) {
					object.addProperty(key, "[redacted]");
				} else if (normalizedKey.equals("ip") || normalizedKey.contains("ip_address")
						|| normalizedKey.equals("ipaddress")) {
					object.addProperty(key, "[redacted]");
				} else {
					redactSensitiveFields(object.get(key));
				}
			}
		} else if (element.isJsonArray()) {
			element.getAsJsonArray().forEach(RelayTrafficMonitor::redactSensitiveFields);
		}
	}
}