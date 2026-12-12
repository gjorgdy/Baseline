package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class RelayTrafficMonitorTest {
	@Test
	@Tag("TestID=VCS-UT-TRF-001")
	void publishesTimestampedFramesWithSensitiveFieldsRedacted() {
		RelayTrafficMonitor monitor = new RelayTrafficMonitor();
		AtomicReference<JsonObject> receivedEvent = new AtomicReference<>();
		Consumer<JsonObject> listener = receivedEvent::set;
		monitor.addListener(listener);

		monitor.record("inbound", "Survival (survival)", """
				{"type":"HELLO","data":{"server_token":"secret-token", "details":{"password":"secret"},"server_name":"Survival", "ip_address":"203.0.113.42"}}
				""");
		monitor.removeListener(listener);

		JsonObject event = receivedEvent.get();
		assertNotNull(event);
		assertEquals("inbound", event.get("direction").getAsString());
		assertEquals("Survival (survival)", event.get("source").getAsString());
		assertEquals("HELLO", event.get("type").getAsString());
		assertNotNull(Instant.parse(event.get("timestamp").getAsString()));
		assertEquals("[redacted]", event.getAsJsonObject("data").get("server_token").getAsString());
		assertEquals("[redacted]", event.getAsJsonObject("data").getAsJsonObject("details")
				.get("password").getAsString());
		assertEquals("[redacted]", event.getAsJsonObject("data").get("ip_address").getAsString());
		assertFalse(event.toString().contains("secret-token"));
		assertFalse(event.toString().contains("203.0.113.42"));
	}
}