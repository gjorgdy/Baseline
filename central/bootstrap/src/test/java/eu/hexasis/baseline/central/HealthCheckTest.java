package eu.hexasis.baseline.central;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HealthCheckTest {
	@Test
	@Tag("TestID=VCS-UT-HLT-001")
	void skipsThePanelProbeOnlyWhenThePanelIsDisabled() {
		assertTrue(HealthCheck.isAdminPanelEnabled(Map.of()));
		assertTrue(HealthCheck.isAdminPanelEnabled(Map.of("WEB_ADMIN_ENABLED", "true")));
		assertFalse(HealthCheck.isAdminPanelEnabled(Map.of("WEB_ADMIN_ENABLED", "false")));
	}
}