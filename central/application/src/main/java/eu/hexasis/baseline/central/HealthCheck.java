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
	private static final URI READINESS_URI = URI.create("http://127.0.0.1:25580/health/ready");

	private HealthCheck() {
	}

	public static void main(String[] args) throws IOException, InterruptedException {
		if (!isAdminPanelEnabled(System.getenv())) {
			return;
		}
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
		HttpRequest request = HttpRequest.newBuilder(READINESS_URI).timeout(Duration.ofSeconds(2)).GET().build();
		HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
		if (response.statusCode() != 200) {
			throw new IOException("Central service is not ready (HTTP " + response.statusCode() + ")");
		}
	}

	static boolean isAdminPanelEnabled(Map<String, String> environment) {
		return !"false".equalsIgnoreCase(environment.getOrDefault("WEB_ADMIN_ENABLED", "true"));
	}
}