package eu.hexasis.baseline.admin;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AdminOidcConfigurationTest {
	@Test
	@Tag("TestID=VCS-UT-OIDC-001")
	void acceptsSecurePublicProviderAndPanelUrls() {
		AdminOidcConfiguration configuration = AdminOidcConfiguration.fromEnvironment(Map.of(
				"ADMIN_OIDC_ISSUER", "https://id.example.test",
				"ADMIN_OIDC_DISCOVERY_URL", "https://id.example.test/.well-known/openid-configuration",
				"ADMIN_OIDC_CLIENT_ID", "baseline-admin",
				"ADMIN_OIDC_CLIENT_SECRET", "client-secret",
				"ADMIN_OIDC_REDIRECT_URI", "https://admin.example.test/auth/callback",
				"ADMIN_OIDC_ALLOWED_SUBJECTS", "pocket-id-subject-1,pocket-id-subject-2"));

		assertEquals("https://id.example.test", configuration.issuer().toString());
		assertEquals("https://admin.example.test/auth/callback", configuration.redirectUri().toString());
		assertEquals(2, configuration.allowedSubjects().size());
		assertTrue(configuration.secureCookies());
	}

	@Test
	@Tag("TestID=VCS-UT-OIDC-002")
	void allowsLoopbackTestingAndTheComposeProviderButRequiresAnAllowlistedSubject() {
		AdminOidcConfiguration configuration = AdminOidcConfiguration.fromEnvironment(Map.of(
				"ADMIN_OIDC_ISSUER", "http://localhost:1411",
				"ADMIN_OIDC_DISCOVERY_URL", "http://pocket-id:1411/.well-known/openid-configuration",
				"ADMIN_OIDC_CLIENT_ID", "baseline-admin",
				"ADMIN_OIDC_CLIENT_SECRET", "client-secret",
				"ADMIN_OIDC_REDIRECT_URI", "http://127.0.0.1/auth/callback",
				"ADMIN_OIDC_ALLOWED_SUBJECTS", "subject-123"));

		assertFalse(configuration.secureCookies());
		assertTrue(configuration.allowedSubjects().contains("subject-123"));
	}

	@Test
	@Tag("TestID=VCS-UT-OIDC-003")
	void rejectsMissingAndUntrustedHttpConfiguration() {
		Map<String, String> missingAllowlist = validEnvironment();
		missingAllowlist.remove("ADMIN_OIDC_ALLOWED_SUBJECTS");
		assertThrows(IllegalArgumentException.class,
				() -> AdminOidcConfiguration.fromEnvironment(missingAllowlist));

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

	private static Map<String, String> validEnvironment() {
		return new HashMap<>(Map.of(
				"ADMIN_OIDC_ISSUER", "https://id.example.test",
				"ADMIN_OIDC_DISCOVERY_URL", "https://id.example.test/.well-known/openid-configuration",
				"ADMIN_OIDC_CLIENT_ID", "baseline-admin",
				"ADMIN_OIDC_CLIENT_SECRET", "client-secret",
				"ADMIN_OIDC_REDIRECT_URI", "https://admin.example.test/auth/callback",
				"ADMIN_OIDC_ALLOWED_SUBJECTS", "subject-123"));
	}
}