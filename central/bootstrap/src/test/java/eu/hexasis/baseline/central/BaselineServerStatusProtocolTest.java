package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineServerStatusProtocolTest {
	@Test
	@Tag("TestID=VCS-UT-STS-004")
	void serverStatusRoundTripsPlayerAndCapacityDetails() {
		BaselineServerStatus status = new BaselineServerStatus(
				"survival", "Survival", 3_661, 20,
				List.of(new BaselineServerStatus.Player(
						UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", "203.0.113.42")));

		BaselineServerStatus decoded = BaselineProtocol.decodeServerStatus(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeServerStatus(status)));

		assertEquals(status.serverId(), decoded.serverId());
		assertEquals(status.serverName(), decoded.serverName());
		assertEquals(status.serverStartedAtMillis(), decoded.serverStartedAtMillis());
		assertEquals(status.maxPlayers(), decoded.maxPlayers());
		assertEquals(status.players(), decoded.players());
		assertEquals(status.platform(), decoded.platform());
	}

	@Test
	@Tag("TestID=VCS-UT-STS-001")
	void encodesStatusUsingLowerSnakeCaseFields() {
		BaselineServerStatus status = new BaselineServerStatus(
				"survival", "Survival", 3_661, 20,
				List.of(new BaselineServerStatus.Player(
						UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex")));

		var data = BaselineProtocol.parseFrame(BaselineProtocol.encodeServerStatus(status)).data();

		assertEquals(Set.of("server_id", "server_name", "platform",
				"server_started_at_millis", "max_players", "players"),
				data.keySet());
		assertEquals(Set.of("id", "username"), data.getAsJsonArray("players").get(0).getAsJsonObject().keySet());
	}

	@Test
	@Tag("TestID=VCS-UT-STS-009")
	void decodesLegacyStatusWithUptimeButNoStartTimestamp() {
		String frame = BaselineProtocol.frame("STATUS", Map.of(
				"server_id", "survival",
				"server_name", "Survival",
				"platform", "minecraft",
				"uptime_seconds", 3_661,
				"max_players", 20,
				"players", List.of()));

		BaselineServerStatus status = BaselineProtocol.decodeServerStatus(BaselineProtocol.parseFrame(frame));

		assertEquals(3_661, status.uptimeSeconds());
		assertTrue(status.serverStartedAtMillis() > 0);
	}

	@Test
	@Tag("TestID=VCS-UT-STS-010")
	void rejectsStatusWithoutStartTimestampOrLegacyUptime() {
		String frame = BaselineProtocol.frame("STATUS", Map.of(
				"server_id", "survival",
				"server_name", "Survival",
				"platform", "minecraft",
				"max_players", 20,
				"players", List.of()));

		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.decodeServerStatus(BaselineProtocol.parseFrame(frame)));
	}

	@Test
	@Tag("TestID=VCS-UT-STS-007")
	void includesServerStartTimestampInStatusFrames() {
		BaselineServerStatus status = new BaselineServerStatus(
				"survival", "Survival", 3_661, 20, List.of());

		var data = BaselineProtocol.parseFrame(BaselineProtocol.encodeServerStatus(status)).data();

		assertTrue(data.has("server_started_at_millis"));
		assertEquals(status.serverStartedAtMillis(), data.get("server_started_at_millis").getAsLong());
	}

	@Test
	@Tag("TestID=VCS-UT-STS-008")
	void calculatesElapsedUptimeFromTheServerStartTimestamp() {
		BaselineServerStatus status = new BaselineServerStatus(
				"survival", "Survival", 3_661, 1_000, 20, List.of(), "minecraft");

		assertEquals(60, status.elapsedUptimeSeconds(61_999));
		assertEquals(0, status.elapsedUptimeSeconds(999));
	}

	@Test
	@Tag("TestID=VCS-UT-STS-002")
	void rejectsLegacyCamelCaseStatusFrames() {
		UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		String frame = BaselineProtocol.frame("STATUS", Map.of(
				"serverId", "survival",
				"serverName", "Survival",
				"uptimeSeconds", 3_661,
				"maxPlayers", 20,
				"players", List.of(Map.of("id", playerId.toString(), "username", "Alex"))));

		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.decodeServerStatus(BaselineProtocol.parseFrame(frame)));
	}

	@Test
	@Tag("TestID=VCS-UT-STS-003")
	void rejectsNonCanonicalPlayerUuids() {
		String frame = BaselineProtocol.frame("STATUS", Map.of(
				"server_id", "survival",
				"server_name", "Survival",
				"uptime_seconds", 3_661,
				"max_players", 20,
				"players", List.of(Map.of(
						"id", "00000000-0000-0000-0000-00000000000A",
						"username", "Alex"))));

		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.decodeServerStatus(BaselineProtocol.parseFrame(frame)));
	}

	@Test
	@Tag("TestID=VCS-UT-STS-005")
	void encodesAndDecodesPlayerIpAddressWhenAvailable() {
		BaselineServerStatus status = new BaselineServerStatus(
				"survival", "Survival", 3_661, 20,
				List.of(new BaselineServerStatus.Player(
						UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", "2001:db8::1")));

		String frame = BaselineProtocol.encodeServerStatus(status);
		var player = BaselineProtocol.parseFrame(frame).data().getAsJsonArray("players").get(0).getAsJsonObject();

		assertEquals("2001:db8::1", player.get("ip_address").getAsString());
		assertEquals(status, BaselineProtocol.decodeServerStatus(BaselineProtocol.parseFrame(frame)));
	}

	@Test
	@Tag("TestID=VCS-UT-STS-006")
	void rejectsInvalidPlayerIpAddress() {
		BaselineServerStatus status = new BaselineServerStatus(
				"survival", "Survival", 3_661, 20,
				List.of(new BaselineServerStatus.Player(
						UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", "example.com")));
		BaselineServerStatus nonAsciiAddressStatus = new BaselineServerStatus(
				"survival", "Survival", 3_661, 20,
				List.of(new BaselineServerStatus.Player(
						UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", "１２.0.0.1")));

		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.encodeServerStatus(status));
		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.encodeServerStatus(nonAsciiAddressStatus));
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
				"server_id", "survival",
				"server_name", "Survival",
				"uptime_seconds", 1.5,
				"max_players", 20,
				"players", List.of()));

		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.decodeServerStatus(BaselineProtocol.parseFrame(frame)));
	}
}
