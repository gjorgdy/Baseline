package eu.hexasis.baseline.central;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ServerHeartbeatMonitorTest {
	@Test
	@Tag("TestID=VCS-UT-HBT-001")
	void reportsServerOfflineAfterOneMinuteWithoutAStatusPacket() {
		ServerHeartbeatMonitor monitor = new ServerHeartbeatMonitor();
		monitor.recordHeartbeat("survival", "Survival", 1_000);

		assertTrue(monitor.claimOfflineServers(60_999).isEmpty());
		assertEquals(List.of(Map.entry("survival", "Survival")), monitor.claimOfflineServers(61_000));
		assertTrue(monitor.claimOfflineServers(62_000).isEmpty());
	}

	@Test
	@Tag("TestID=VCS-UT-HBT-002")
	void startsANewOfflineAlertPeriodAfterAStatusPacketArrives() {
		ServerHeartbeatMonitor monitor = new ServerHeartbeatMonitor();
		monitor.recordHeartbeat("survival", "Survival", 1_000);
		monitor.claimOfflineServers(61_000);

		monitor.recordHeartbeat("survival", "Survival", 70_000);

		assertTrue(monitor.claimOfflineServers(129_999).isEmpty());
		assertEquals(List.of(Map.entry("survival", "Survival")), monitor.claimOfflineServers(130_000));
	}

	@Test
	@Tag("TestID=VCS-UT-HBT-003")
	void monitorsNewServersBeforeTheirFirstStatusPacket() {
		ServerHeartbeatMonitor monitor = new ServerHeartbeatMonitor();
		monitor.recordServerRegistration("fabric", "Fabric", 1_000);

		assertNull(monitor.lastHeartbeatAtMillis("fabric"));
		assertTrue(monitor.claimOfflineServers(60_999).isEmpty());
		assertEquals(List.of(Map.entry("fabric", "Fabric")), monitor.claimOfflineServers(61_000));
	}
}