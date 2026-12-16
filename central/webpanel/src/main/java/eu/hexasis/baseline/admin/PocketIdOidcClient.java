package eu.hexasis.baseline.admin;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.oauth2.sdk.AuthorizationCode;
import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.Scope;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.TokenResponse;
import com.nimbusds.oauth2.sdk.auth.ClientSecretBasic;
import com.nimbusds.oauth2.sdk.auth.Secret;
import com.nimbusds.oauth2.sdk.http.HTTPRequest;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.openid.connect.sdk.AuthenticationRequest;
import com.nimbusds.openid.connect.sdk.Nonce;
import com.nimbusds.openid.connect.sdk.OIDCTokenResponse;
import com.nimbusds.openid.connect.sdk.OIDCTokenResponseParser;
import com.nimbusds.openid.connect.sdk.op.OIDCProviderMetadata;
import com.nimbusds.openid.connect.sdk.validators.IDTokenValidator;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.util.List;
import java.util.Optional;

/** Performs Pocket ID authorization-code login and manages opaque admin sessions. */
public final class PocketIdOidcClient implements AdminAuthenticator {
	private static final System.Logger LOGGER = System.getLogger(PocketIdOidcClient.class.getName());
	private static final int HTTP_TIMEOUT_MILLIS = 5_000;
	private static final int MAX_METADATA_BYTES = 64 * 1024;
	private static final int MAX_JWKS_BYTES = 256 * 1024;
	private static final JWSAlgorithm ID_TOKEN_ALGORITHM = JWSAlgorithm.RS256;
	private final AdminOidcConfiguration configuration;
	private final AdminSessionStore sessions = new AdminSessionStore();
	private volatile OIDCProviderMetadata providerMetadata;
	private volatile IDTokenValidator idTokenValidator;

	/**
	 * Creates a Pocket ID OIDC client without making network requests.
	 *
	 * @param configuration validated OIDC settings
	 * @throws IllegalArgumentException if the configuration is null
	 */
	public PocketIdOidcClient(AdminOidcConfiguration configuration) {
		if (configuration == null) {
			throw new IllegalArgumentException("OIDC configuration must not be null");
		}
		this.configuration = configuration;
	}

	@Override
	public URI issuer() {
		return configuration.issuer();
	}

	@Override
	public URI authorizationUri() throws IOException {
		OIDCProviderMetadata metadata = providerMetadata();
		State state = new State();
		Nonce nonce = new Nonce();
		CodeVerifier codeVerifier = new CodeVerifier();
		AuthenticationRequest request = new AuthenticationRequest.Builder(
				ResponseType.CODE, new Scope("openid", "groups"),
				new ClientID(configuration.clientId()), configuration.redirectUri())
				.endpointURI(metadata.getAuthorizationEndpointURI())
				.state(state)
				.nonce(nonce)
				.codeChallenge(codeVerifier, CodeChallengeMethod.S256)
				.build();
		sessions.createPendingLogin(state.getValue(), nonce.getValue(), codeVerifier.getValue());
		return request.toURI();
	}

	@Override
	public AdminSession completeLogin(String authorizationCode, String state) throws IOException {
		PendingOidcLogin pendingLogin = sessions.consumePendingLogin(state);
		if (pendingLogin == null || authorizationCode == null || authorizationCode.isBlank()
				|| authorizationCode.length() > 4096) {
			throw new SecurityException("OIDC authorization response is invalid or expired");
		}
		try {
			OIDCProviderMetadata metadata = providerMetadata();
			AuthorizationCodeGrant grant = new AuthorizationCodeGrant(
					new AuthorizationCode(authorizationCode), configuration.redirectUri(),
					new CodeVerifier(pendingLogin.codeVerifier()));
			TokenRequest tokenRequest = new TokenRequest(metadata.getTokenEndpointURI(),
					new ClientSecretBasic(new ClientID(configuration.clientId()),
							new Secret(configuration.clientSecret())), grant);
			HTTPRequest httpRequest = tokenRequest.toHTTPRequest();
			httpRequest.setConnectTimeout(HTTP_TIMEOUT_MILLIS);
			httpRequest.setReadTimeout(HTTP_TIMEOUT_MILLIS);
			httpRequest.setFollowRedirects(false);
			TokenResponse tokenResponse = OIDCTokenResponseParser.parse(httpRequest.send());
			if (!(tokenResponse instanceof OIDCTokenResponse oidcTokenResponse)
					|| oidcTokenResponse.getOIDCTokens().getIDToken() == null) {
				throw new SecurityException("OIDC token response did not contain a valid ID token");
			}
			var claims = idTokenValidator().validate(
					oidcTokenResponse.getOIDCTokens().getIDToken(), new Nonce(pendingLogin.nonce()));
			String subject = claims.getSubject().getValue();
			Object groupClaim = claims.getClaim("groups");
			if (!(groupClaim instanceof List<?> groups)) {
				throw new SecurityException("OIDC user is not a member of an authorized Pocket ID group");
			}
			boolean administrator = groups.stream().anyMatch(group -> group instanceof String groupName
					&& configuration.allowedGroups().contains(groupName));
			String viewerGroup = configuration.viewerGroup().orElse(null);
			boolean viewer = viewerGroup != null && groups.contains(viewerGroup);
			if (!administrator && !viewer) {
				throw new SecurityException("OIDC user is not a member of an authorized Pocket ID group");
			}
			return sessions.createSession(subject, viewer && !administrator);
		} catch (SecurityException exception) {
			throw exception;
		} catch (Exception exception) {
			LOGGER.log(System.Logger.Level.WARNING, "Pocket ID sign-in validation failed", exception);
			throw new IOException("Pocket ID sign-in could not be validated", exception);
		}
	}

	@Override
	public void cancelLogin(String state) {
		sessions.removePendingLogin(state);
	}

	@Override
	public Optional<AdminSession> findSession(String sessionId) {
		return sessions.findSession(sessionId);
	}

	@Override
	public void logout(String sessionId) {
		sessions.logout(sessionId);
	}

	@Override
	public boolean secureCookies() {
		return configuration.secureCookies();
	}

	private OIDCProviderMetadata providerMetadata() throws IOException {
		OIDCProviderMetadata metadata = providerMetadata;
		if (metadata != null) {
			return metadata;
		}
		synchronized (this) {
			if (providerMetadata != null) {
				return providerMetadata;
			}
			DefaultResourceRetriever retriever = new DefaultResourceRetriever(
					HTTP_TIMEOUT_MILLIS, HTTP_TIMEOUT_MILLIS, MAX_METADATA_BYTES);
			try {
				var resource = retriever.retrieveResource(configuration.discoveryUri().toURL());
				OIDCProviderMetadata resolvedMetadata = OIDCProviderMetadata.parse(resource.getContent());
				if (!configuration.issuer().toString().equals(resolvedMetadata.getIssuer().getValue())) {
					throw new IOException("Pocket ID discovery issuer does not match ADMIN_OIDC_ISSUER");
				}
				validateProviderEndpoint(resolvedMetadata.getAuthorizationEndpointURI(), "authorization", false);
				validateProviderEndpoint(resolvedMetadata.getTokenEndpointURI(), "token", true);
				validateProviderEndpoint(resolvedMetadata.getJWKSetURI(), "signing-key", true);
				if (resolvedMetadata.getAuthorizationEndpointURI() == null
						|| resolvedMetadata.getTokenEndpointURI() == null
						|| resolvedMetadata.getJWKSetURI() == null
						|| resolvedMetadata.getIDTokenJWSAlgs() == null
						|| !resolvedMetadata.getIDTokenJWSAlgs().contains(ID_TOKEN_ALGORITHM)) {
					throw new IOException("Pocket ID discovery metadata is missing required RS256 endpoints");
				}
				providerMetadata = resolvedMetadata;
				return resolvedMetadata;
			} catch (ParseException exception) {
				throw new IOException("Pocket ID discovery metadata is invalid", exception);
			}
		}
	}

	private void validateProviderEndpoint(URI endpoint, String endpointName, boolean allowInternalHttp)
			throws IOException {
		if (endpoint == null || endpoint.getHost() == null || endpoint.getRawUserInfo() != null
				|| endpoint.getRawFragment() != null) {
			throw new IOException("Pocket ID " + endpointName + " endpoint is invalid");
		}
		boolean https = "https".equalsIgnoreCase(endpoint.getScheme());
		boolean localHttpIssuer = "http".equalsIgnoreCase(configuration.issuer().getScheme())
				&& AdminOidcConfiguration.isLoopbackHost(configuration.issuer().getHost());
		boolean localEndpoint = AdminOidcConfiguration.isLoopbackHost(endpoint.getHost())
				|| endpoint.getHost().equalsIgnoreCase("pocket-id");
		boolean trustedComposeEndpoint = allowInternalHttp && endpoint.getHost().equalsIgnoreCase("pocket-id")
				&& (endpoint.getPort() == 1411 || endpoint.getPort() == -1);
		if (!https && !("http".equalsIgnoreCase(endpoint.getScheme()) && localHttpIssuer && localEndpoint)
				&& !("http".equalsIgnoreCase(endpoint.getScheme()) && trustedComposeEndpoint)) {
			throw new IOException("Pocket ID " + endpointName + " endpoint must use HTTPS");
		}
	}

	private IDTokenValidator idTokenValidator() throws IOException {
		IDTokenValidator validator = idTokenValidator;
		if (validator != null) {
			return validator;
		}
		synchronized (this) {
			if (idTokenValidator != null) {
				return idTokenValidator;
			}
			try {
				URL jwkSetUrl = providerMetadata().getJWKSetURI().toURL();
				DefaultResourceRetriever retriever = new DefaultResourceRetriever(
						HTTP_TIMEOUT_MILLIS, HTTP_TIMEOUT_MILLIS, MAX_JWKS_BYTES);
				idTokenValidator = new IDTokenValidator(new Issuer(configuration.issuer().toString()),
						new ClientID(configuration.clientId()), ID_TOKEN_ALGORITHM, jwkSetUrl, retriever);
				return idTokenValidator;
			} catch (Exception exception) {
				throw new IOException("Pocket ID signing-key configuration is invalid", exception);
			}
		}
	}
}