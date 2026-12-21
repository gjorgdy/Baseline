package eu.hexasis.baseline.central;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Probes the loopback readiness endpoint for container health checks. */
public final class HealthCheck {
	static final String WEB_ADMIN_PORT = "WEB_ADMIN_PORT";
	static final int DEFAULT_WEB_ADMIN_PORT = 80;

	private HealthCheck() {
	}

	public static void main(String[] args) throws IOException, InterruptedException {
		Map<String, String> environment = System.getenv();
		if (!isAdminPanelEnabled(environment)) {
			return;
		}
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
		HttpRequest request = HttpRequest.newBuilder(readinessUri(environment))
				.timeout(Duration.ofSeconds(2)).GET().build();
		HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
		if (response.statusCode() != 200) {
			throw new IOException("Central service is not ready (HTTP " + response.statusCode() + ")");
		}
	}

	static boolean isAdminPanelEnabled(Map<String, String> environment) {
		return !"false".equalsIgnoreCase(environment.getOrDefault("WEB_ADMIN_ENABLED", "true"));
	}

	static URI readinessUri(Map<String, String> environment) {
		String portValue = environment.getOrDefault(WEB_ADMIN_PORT, Integer.toString(DEFAULT_WEB_ADMIN_PORT));
		int port;
		try {
			port = Integer.parseInt(portValue);
		} catch (NumberFormatException exception) {
			throw new IllegalArgumentException("WEB_ADMIN_PORT must be between 1 and 65535", exception);
		}
		if (port < 1 || port > 65535) {
			throw new IllegalArgumentException("WEB_ADMIN_PORT must be between 1 and 65535");
		}
		return URI.create("http://127.0.0.1:" + port + "/health/ready");
	}
}