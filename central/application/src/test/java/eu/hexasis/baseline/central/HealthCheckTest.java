package eu.hexasis.baseline.central;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class HealthCheckTest {
	@Test
	@Tag("TestID=VCS-UT-HLT-001")
	void probesTheConfiguredWebAdminListenerPort() {
		assertEquals(URI.create("http://127.0.0.1:80/health/ready"), HealthCheck.readinessUri(Map.of()));
		assertEquals(URI.create("http://127.0.0.1:8080/health/ready"),
				HealthCheck.readinessUri(Map.of("WEB_ADMIN_PORT", "8080")));
	}

	@Test
	@Tag("TestID=VCS-UT-HLT-002")
	void rejectsInvalidWebAdminListenerPort() {
		assertThrows(IllegalArgumentException.class,
				() -> HealthCheck.readinessUri(Map.of("WEB_ADMIN_PORT", "70000")));
		assertThrows(IllegalArgumentException.class,
				() -> HealthCheck.readinessUri(Map.of("WEB_ADMIN_PORT", "not-a-port")));
	}
}