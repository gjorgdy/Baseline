package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineServerStatusProtocolTest {
	@Test
	void serverStatusRoundTripsPlayerAndCapacityDetails() {
		BaselineServerStatus status = new BaselineServerStatus(
				"survival", "Survival", 3_661, 20,
				List.of(new BaselineServerStatus.Player(
						UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex")));

		assertEquals(status, BaselineProtocol.decodeServerStatus(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeServerStatus(status))));
	}

	@Test
	void serverStatusRejectsInvalidCountsAndUptime() {
		BaselineServerStatus negativeCapacity = new BaselineServerStatus("survival", "Survival", 10, -1, List.of());
		BaselineServerStatus negativeUptime =
				new BaselineServerStatus("survival", "Survival", -1, 10, List.of());

		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.encodeServerStatus(negativeCapacity));
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.encodeServerStatus(negativeUptime));
	}

	@Test
	void serverStatusRejectsFractionalNumericFields() {
		String frame = BaselineProtocol.frame("STATUS", Map.of(
				"serverId", "survival",
				"serverName", "Survival",
				"uptimeSeconds", 1.5,
				"maxPlayers", 20,
				"players", List.of()));

		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.decodeServerStatus(BaselineProtocol.parseFrame(frame)));
	}
}
