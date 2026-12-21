package eu.hexasis.baseline.admin;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AdminPanelBrandingTest {
	@Test
	@Tag("TestID=VCS-UT-BRD-003")
	void servesConfiguredLogoOnPanelAndErrorPagesWithScopedImagePolicy() throws Exception {
		String imageUrl = "https://images.example.test:8443/baseline.svg";
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyService(), null,
				System.currentTimeMillis(), () -> "Baseline", () -> imageUrl)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI baseUri = URI.create("http://127.0.0.1:" + panel.port());

			HttpResponse<String> page = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/overview")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(200, page.statusCode());
			assertTrue(page.body().contains("name=\"baseline-logo-url\" content=\"" + imageUrl + "\""));
			assertTrue(page.body().contains("href=\"" + imageUrl + "\""));
			assertTrue(page.headers().firstValue("Content-Security-Policy").orElseThrow()
					.contains("img-src 'self' https://tile.openstreetmap.org https://images.example.test:8443"));

			HttpResponse<String> errorPage = client.send(
					HttpRequest.newBuilder(baseUri.resolve("/missing-page")).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			assertEquals(404, errorPage.statusCode());
			assertTrue(errorPage.body().contains("<img class=\"brand-mark\" src=\"" + imageUrl + "\" alt=\"\">"));
			assertTrue(errorPage.body().contains("href=\"/themes/clean-dark.css\""));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-THM-002")
	void errorPagesUseSelectedThemeAndDefaultForUnsupportedTheme() throws Exception {
		try (AdminPanel panel = new AdminPanel(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), emptyService(), null)) {
			panel.start();
			HttpClient client = HttpClient.newHttpClient();
			URI errorUri = URI.create("http://127.0.0.1:" + panel.port()).resolve("/missing-page");
			for (String[] theme : new String[][] {
					{"clean", "clean"}, {"amoled", "clean-darker"}, {"invalid-theme", "clean-dark"}
			}) {
				HttpResponse<String> errorPage = client.send(
						HttpRequest.newBuilder(errorUri)
								.header("Cookie", "baseline-admin-theme=" + theme[0])
								.GET().build(),
						HttpResponse.BodyHandlers.ofString());
				assertEquals(404, errorPage.statusCode());
				assertTrue(errorPage.body().contains("href=\"/themes/" + theme[1] + ".css\""));
			}
		}
	}

	private static AdminPanelService emptyService() {
		return new AdminPanelService() {
			@Override
			public JsonObject overview() {
				return new JsonObject();
			}

			@Override
			public String perform(String action, JsonObject fields) {
				return "performed";
			}
		};
	}
}