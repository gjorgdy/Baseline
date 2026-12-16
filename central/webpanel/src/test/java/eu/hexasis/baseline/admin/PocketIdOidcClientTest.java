package eu.hexasis.baseline.admin;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PocketIdOidcClientTest {
	private static final String CLIENT_ID = "baseline-admin-test";
	private static final String CLIENT_SECRET = "local-test-client-secret";
	private static final String ALLOWED_SUBJECT = "allowed-admin-subject";
	private static final String ALLOWED_GROUP = "baseline-admin";
	private static final String KEY_ID = "test-signing-key";

	@Test
	@Tag("TestID=VCS-UT-OIDC-004")
	void validatesDiscoveryPkceSignedTokensNonceAndTheGroupAllowlist() throws Exception {
		KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
		keyPairGenerator.initialize(2048);
		KeyPair signingKey = keyPairGenerator.generateKeyPair();
		RSAKey publicKey = new RSAKey.Builder((RSAPublicKey) signingKey.getPublic())
				.keyID(KEY_ID).build();
		AtomicReference<String> requestedNonce = new AtomicReference<>();
		AtomicReference<String> returnedNonce = new AtomicReference<>();
		AtomicReference<String> tokenSubject = new AtomicReference<>("group-member-subject");
		AtomicReference<List<String>> tokenGroups = new AtomicReference<>(List.of(ALLOWED_GROUP));
		AtomicReference<String> submittedCodeVerifier = new AtomicReference<>();
		AtomicReference<String> tokenAuthorization = new AtomicReference<>();
		HttpServer provider = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		String providerOrigin = "http://127.0.0.1:" + provider.getAddress().getPort();
		provider.createContext("/.well-known/openid-configuration", exchange -> sendJson(exchange, """
				{"issuer":"%s","authorization_endpoint":"%s/authorize","token_endpoint":"%s/token",
				"jwks_uri":"%s/jwks","response_types_supported":["code"],
				"subject_types_supported":["public"],"id_token_signing_alg_values_supported":["RS256"],
				"token_endpoint_auth_methods_supported":["client_secret_basic"],
				"code_challenge_methods_supported":["S256"]}
				""".formatted(providerOrigin, providerOrigin, providerOrigin, providerOrigin)));
		provider.createContext("/jwks", exchange -> sendJson(exchange,
				"{\"keys\":[" + publicKey.toPublicJWK().toJSONString() + "]}"));
		provider.createContext("/token", exchange -> {
			try {
				String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
				Map<String, String> form = parseParameters(requestBody);
				submittedCodeVerifier.set(form.get("code_verifier"));
				tokenAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
				String idToken = createIdToken(signingKey, providerOrigin,
						tokenSubject.get(), returnedNonce.get(), tokenGroups.get());
				sendJson(exchange, """
						{"access_token":"access-token","token_type":"Bearer","expires_in":3600,"id_token":"%s"}
						""".formatted(idToken));
			} catch (Exception exception) {
				sendJson(exchange, 500, "{}");
			}
		});
		provider.start();
		try {
			AdminOidcConfiguration configuration = AdminOidcConfiguration.fromEnvironment(Map.of(
					"ADMIN_OIDC_ISSUER", providerOrigin,
					"ADMIN_OIDC_DISCOVERY_URL", providerOrigin + "/.well-known/openid-configuration",
					"ADMIN_OIDC_CLIENT_ID", CLIENT_ID,
					"ADMIN_OIDC_CLIENT_SECRET", CLIENT_SECRET,
					"ADMIN_OIDC_REDIRECT_URI", providerOrigin + "/auth/callback",
					"ADMIN_OIDC_ALLOWED_GROUPS", ALLOWED_GROUP,
					"ADMIN_OIDC_VIEWER_GROUP", "baseline-viewers"));
			PocketIdOidcClient client = new PocketIdOidcClient(configuration);

			URI authorizationUri = client.authorizationUri();
			Map<String, String> authorizationParameters = parseParameters(authorizationUri.getRawQuery());
			assertEquals("code", authorizationParameters.get("response_type"));
			assertEquals("S256", authorizationParameters.get("code_challenge_method"));
			assertTrue(authorizationParameters.get("scope").contains("openid"));
			assertTrue(authorizationParameters.get("scope").contains("groups"));
			requestedNonce.set(authorizationParameters.get("nonce"));
			returnedNonce.set(requestedNonce.get());
			String expectedState = authorizationParameters.get("state");

			AdminSession session = client.completeLogin("one-time-code", expectedState);
			assertEquals("group-member-subject", session.subject());
			assertFalse(session.viewer());
			assertEquals(43, session.sessionId().length());
			assertTrue(client.findSession(session.sessionId()).isPresent());
			assertNotNull(submittedCodeVerifier.get());
			assertEquals("Basic " + Base64.getEncoder().encodeToString(
					(CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8)), tokenAuthorization.get());
			String expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
					MessageDigest.getInstance("SHA-256")
							.digest(submittedCodeVerifier.get().getBytes(StandardCharsets.US_ASCII)));
			assertEquals(expectedChallenge, authorizationParameters.get("code_challenge"));
			assertThrows(SecurityException.class, () -> client.completeLogin("one-time-code", expectedState));

			Map<String, String> viewerLogin = parseParameters(client.authorizationUri().getRawQuery());
			requestedNonce.set(viewerLogin.get("nonce"));
			returnedNonce.set(requestedNonce.get());
			tokenSubject.set("viewer-subject");
			tokenGroups.set(List.of("baseline-viewers"));
			AdminSession viewerSession = client.completeLogin("one-time-code", viewerLogin.get("state"));
			assertEquals("viewer-subject", viewerSession.subject());
			assertTrue(viewerSession.viewer());
			assertTrue(client.findSession(viewerSession.sessionId()).orElseThrow().viewer());

			Map<String, String> administratorViewerLogin = parseParameters(client.authorizationUri().getRawQuery());
			requestedNonce.set(administratorViewerLogin.get("nonce"));
			returnedNonce.set(requestedNonce.get());
			tokenGroups.set(List.of("baseline-viewers", ALLOWED_GROUP));
			assertFalse(client.completeLogin("one-time-code", administratorViewerLogin.get("state")).viewer());

			Map<String, String> deniedLogin = parseParameters(client.authorizationUri().getRawQuery());
			requestedNonce.set(deniedLogin.get("nonce"));
			returnedNonce.set(requestedNonce.get());
			tokenSubject.set(ALLOWED_SUBJECT);
			tokenGroups.set(List.of("regular-users"));
			assertThrows(SecurityException.class,
					() -> client.completeLogin("one-time-code", deniedLogin.get("state")));

			Map<String, String> invalidNonceLogin = parseParameters(client.authorizationUri().getRawQuery());
			requestedNonce.set(invalidNonceLogin.get("nonce"));
			returnedNonce.set("incorrect-nonce");
			tokenGroups.set(List.of(ALLOWED_GROUP));
			assertThrows(java.io.IOException.class,
					() -> client.completeLogin("one-time-code", invalidNonceLogin.get("state")));

			client.logout(session.sessionId());
			assertTrue(client.findSession(session.sessionId()).isEmpty());
		} finally {
			provider.stop(0);
		}
	}

	private static String createIdToken(
			KeyPair signingKey, String issuer, String subject, String nonce, List<String> groups)
			throws Exception {
		Instant now = Instant.now();
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.issuer(issuer)
				.subject(subject)
				.audience(CLIENT_ID)
				.issueTime(Date.from(now))
				.expirationTime(Date.from(now.plusSeconds(300)))
				.claim("nonce", nonce)
				.claim("groups", groups)
				.build();
		SignedJWT signedJWT = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
				.keyID(KEY_ID).type(JOSEObjectType.JWT).build(), claims);
		signedJWT.sign(new RSASSASigner(signingKey.getPrivate()));
		return signedJWT.serialize();
	}

	private static Map<String, String> parseParameters(String rawParameters) {
		Map<String, String> parameters = new HashMap<>();
		for (String pair : rawParameters.split("&")) {
			String[] parts = pair.split("=", 2);
			parameters.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
					parts.length == 1 ? "" : URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
		}
		return parameters;
	}

	private static void sendJson(HttpExchange exchange, String body) throws java.io.IOException {
		sendJson(exchange, 200, body);
	}

	private static void sendJson(HttpExchange exchange, int status, String body) throws java.io.IOException {
		byte[] response = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.sendResponseHeaders(status, response.length);
		exchange.getResponseBody().write(response);
		exchange.close();
	}
}