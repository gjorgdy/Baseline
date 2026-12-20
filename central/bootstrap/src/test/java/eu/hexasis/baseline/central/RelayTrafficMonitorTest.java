package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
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

	@Test
	@Tag("TestID=VCS-UT-TRF-002")
	void countsInboundChatAndExpiresPacketTotalsFromRollingWindowsWithoutListeners() {
		AtomicLong currentTimeMillis = new AtomicLong(1_800_000_000_000L);
		Clock clock = new Clock() {
			@Override
			public ZoneId getZone() {
				return ZoneOffset.UTC;
			}

			@Override
			public Clock withZone(ZoneId zone) {
				return Clock.fixed(instant(), zone);
			}

			@Override
			public Instant instant() {
				return Instant.ofEpochMilli(currentTimeMillis.get());
			}
		};
		RelayTrafficMonitor monitor = new RelayTrafficMonitor(clock);
		monitor.record("inbound", "Survival", "MESSAGE", new JsonObject());
		monitor.record("outbound", "Survival", "CHAT", new JsonObject());
		monitor.record("inbound", "Survival", "CHAT", new JsonObject());

		JsonObject initialStatistics = monitor.statistics();
		assertEquals(3, initialStatistics.get("packetsLastHour").getAsLong());
		assertEquals(1, initialStatistics.get("messagesLastHour").getAsLong());
		assertEquals(3, initialStatistics.get("packetsLastDay").getAsLong());
		assertEquals(1, initialStatistics.get("messagesLastDay").getAsLong());

		currentTimeMillis.addAndGet(3_601_000L);
		JsonObject hourlyStatistics = monitor.statistics();
		assertEquals(0, hourlyStatistics.get("packetsLastHour").getAsLong());
		assertEquals(0, hourlyStatistics.get("messagesLastHour").getAsLong());
		assertEquals(3, hourlyStatistics.get("packetsLastDay").getAsLong());

		currentTimeMillis.addAndGet(82_800_000L);
		JsonObject dailyStatistics = monitor.statistics();
		assertEquals(0, dailyStatistics.get("packetsLastDay").getAsLong());
		assertEquals(0, dailyStatistics.get("messagesLastDay").getAsLong());
	}
}