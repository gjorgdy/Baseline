package eu.hexasis.baseline.admin;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AdminOidcConfigurationTest {
	@Test
	@Tag("TestID=VCS-UT-OIDC-006")
	void treatsBlankOidcValuesAsNotConfiguredAndRejectsPartialConfiguration(@TempDir Path temporaryDirectory)
				throws Exception {
		Path envFile = temporaryDirectory.resolve(".env");
		Files.writeString(envFile, """
				ADMIN_OIDC_ISSUER=
				ADMIN_OIDC_DISCOVERY_URL=
				ADMIN_OIDC_CLIENT_ID=
				ADMIN_OIDC_CLIENT_SECRET=
				ADMIN_OIDC_REDIRECT_URI=
				ADMIN_OIDC_ALLOWED_GROUPS=
				""");

		assertEquals(Optional.empty(), AdminOidcConfiguration.fromEnvironmentFileIfConfigured(envFile, Map.of()));
		assertThrows(IllegalArgumentException.class, () -> AdminOidcConfiguration.fromEnvironmentIfConfigured(
				Map.of("ADMIN_OIDC_CLIENT_ID", "partially-configured")));
	}

	@Test
	@Tag("TestID=VCS-UT-OIDC-001")
	void acceptsSecurePublicProviderAndPanelUrls() {
		AdminOidcConfiguration configuration = AdminOidcConfiguration.fromEnvironment(Map.of(
				"ADMIN_OIDC_ISSUER", "https://id.example.test",
				"ADMIN_OIDC_DISCOVERY_URL", "https://id.example.test/.well-known/openid-configuration",
				"ADMIN_OIDC_CLIENT_ID", "baseline-admin",
				"ADMIN_OIDC_CLIENT_SECRET", "client-secret",
				"ADMIN_OIDC_REDIRECT_URI", "https://admin.example.test/auth/callback",
				"ADMIN_OIDC_ALLOWED_GROUPS", "baseline-admin,operations"));

		assertEquals("https://id.example.test", configuration.issuer().toString());
		assertEquals("https://admin.example.test/auth/callback", configuration.redirectUri().toString());
		assertEquals(2, configuration.allowedGroups().size());
		assertTrue(configuration.secureCookies());
	}

	@Test
	@Tag("TestID=VCS-UT-OIDC-002")
	void allowsLoopbackTestingAndTheComposeProviderWithAnAllowedGroup() {
		AdminOidcConfiguration configuration = AdminOidcConfiguration.fromEnvironment(Map.of(
				"ADMIN_OIDC_ISSUER", "http://localhost:1411",
				"ADMIN_OIDC_DISCOVERY_URL", "http://pocket-id:1411/.well-known/openid-configuration",
				"ADMIN_OIDC_CLIENT_ID", "baseline-admin",
				"ADMIN_OIDC_CLIENT_SECRET", "client-secret",
				"ADMIN_OIDC_REDIRECT_URI", "http://127.0.0.1/auth/callback",
				"ADMIN_OIDC_ALLOWED_GROUPS", "baseline-admin"));

		assertFalse(configuration.secureCookies());
		assertTrue(configuration.allowedGroups().contains("baseline-admin"));
	}

	@Test
	@Tag("TestID=VCS-UT-OIDC-005")
	void loadsDotenvSettingsAndLetsProcessEnvironmentOverrideThem(@TempDir Path temporaryDirectory)
				throws Exception {
		Path envFile = temporaryDirectory.resolve(".env");
		Files.writeString(envFile, """
				# Local OIDC settings
				ADMIN_OIDC_ISSUER=http://localhost:1411
				ADMIN_OIDC_DISCOVERY_URL=http://localhost:1411/.well-known/openid-configuration
				ADMIN_OIDC_CLIENT_ID=dotenv-client
				ADMIN_OIDC_CLIENT_SECRET="dotenv-secret"
				ADMIN_OIDC_REDIRECT_URI=http://127.0.0.1:25580/auth/callback
				ADMIN_OIDC_ALLOWED_GROUPS=baseline-admin
				""");

		AdminOidcConfiguration configuration = AdminOidcConfiguration.fromEnvironmentFile(envFile,
				Map.of("ADMIN_OIDC_CLIENT_ID", "process-client"));

		assertEquals("http://localhost:1411", configuration.issuer().toString());
		assertEquals("process-client", configuration.clientId());
		assertEquals("dotenv-secret", configuration.clientSecret());
		assertTrue(configuration.allowedGroups().contains("baseline-admin"));
	}

	@Test
	@Tag("TestID=VCS-UT-OIDC-003")
	void rejectsMissingAndUntrustedHttpConfiguration() {
		Map<String, String> missingGroupAllowlist = validEnvironment();
		missingGroupAllowlist.remove("ADMIN_OIDC_ALLOWED_GROUPS");
		assertThrows(IllegalArgumentException.class,
				() -> AdminOidcConfiguration.fromEnvironment(missingGroupAllowlist));

		Map<String, String> publicHttpIssuer = validEnvironment();
		publicHttpIssuer.put("ADMIN_OIDC_ISSUER", "http://id.example.test");
		assertThrows(IllegalArgumentException.class,
				() -> AdminOidcConfiguration.fromEnvironment(publicHttpIssuer));

		Map<String, String> publicHttpRedirect = validEnvironment();
		publicHttpRedirect.put("ADMIN_OIDC_REDIRECT_URI", "http://admin.example.test/auth/callback");
		assertThrows(IllegalArgumentException.class,
				() -> AdminOidcConfiguration.fromEnvironment(publicHttpRedirect));

		Map<String, String> publicHttpDiscovery = validEnvironment();
		publicHttpDiscovery.put("ADMIN_OIDC_DISCOVERY_URL", "http://id.example.test/.well-known/openid-configuration");
		assertThrows(IllegalArgumentException.class,
				() -> AdminOidcConfiguration.fromEnvironment(publicHttpDiscovery));
	}

	@Test
	@Tag("TestID=VCS-UT-OIDC-007")
	void acceptsAnOptionalViewerGroup() {
		Map<String, String> environment = validEnvironment();
		environment.put("ADMIN_OIDC_VIEWER_GROUP", " baseline-viewers ");

		assertEquals(Optional.of("baseline-viewers"),
				AdminOidcConfiguration.fromEnvironment(environment).viewerGroup());

		environment.put("ADMIN_OIDC_VIEWER_GROUP", " ");
		assertEquals(Optional.empty(), AdminOidcConfiguration.fromEnvironment(environment).viewerGroup());
	}

	private static Map<String, String> validEnvironment() {
		return new HashMap<>(Map.of(
				"ADMIN_OIDC_ISSUER", "https://id.example.test",
				"ADMIN_OIDC_DISCOVERY_URL", "https://id.example.test/.well-known/openid-configuration",
				"ADMIN_OIDC_CLIENT_ID", "baseline-admin",
				"ADMIN_OIDC_CLIENT_SECRET", "client-secret",
				"ADMIN_OIDC_REDIRECT_URI", "https://admin.example.test/auth/callback",
				"ADMIN_OIDC_ALLOWED_GROUPS", "baseline-admin"));
	}
}