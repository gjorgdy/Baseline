package eu.hexasis.baseline.admin;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Validated configuration for the admin panel's OpenID Connect client. */
public final class AdminOidcConfiguration {
	private static final String ISSUER = "ADMIN_OIDC_ISSUER";
	private static final String DISCOVERY_URL = "ADMIN_OIDC_DISCOVERY_URL";
	private static final String CLIENT_ID = "ADMIN_OIDC_CLIENT_ID";
	private static final String CLIENT_SECRET = "ADMIN_OIDC_CLIENT_SECRET";
	private static final String REDIRECT_URI = "ADMIN_OIDC_REDIRECT_URI";
	private static final String ALLOWED_SUBJECTS = "ADMIN_OIDC_ALLOWED_SUBJECTS";

	private final URI issuer;
	private final URI discoveryUri;
	private final String clientId;
	private final String clientSecret;
	private final URI redirectUri;
	private final Set<String> allowedSubjects;

	private AdminOidcConfiguration(
			URI issuer, URI discoveryUri, String clientId, String clientSecret,
			URI redirectUri, Set<String> allowedSubjects) {
		this.issuer = issuer;
		this.discoveryUri = discoveryUri;
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.redirectUri = redirectUri;
		this.allowedSubjects = Set.copyOf(allowedSubjects);
	}

	/**
	 * Reads and validates OIDC settings from the supplied environment map.
	 *
	 * @param environment process environment values
	 * @return validated OIDC configuration
	 * @throws IllegalArgumentException if a required value is missing or invalid
	 */
	public static AdminOidcConfiguration fromEnvironment(Map<String, String> environment) {
		if (environment == null) {
			throw new IllegalArgumentException("OIDC environment values are required");
		}
		URI issuer = parseUri(required(environment, ISSUER), ISSUER, true, false);
		URI discoveryUri = parseUri(required(environment, DISCOVERY_URL), DISCOVERY_URL, true, true);
		String clientId = required(environment, CLIENT_ID);
		if (clientId.length() > 256 || containsControlCharacters(clientId)) {
			throw new IllegalArgumentException(CLIENT_ID
					+ " must not exceed 256 characters or contain control characters");
		}
		String clientSecret = required(environment, CLIENT_SECRET);
		if (clientSecret.length() > 4096 || containsControlCharacters(clientSecret)) {
			throw new IllegalArgumentException(CLIENT_SECRET + " is too long or contains control characters");
		}
		URI redirectUri = parseUri(required(environment, REDIRECT_URI), REDIRECT_URI, true, false);
		if (!"/auth/callback".equals(redirectUri.getRawPath())) {
			throw new IllegalArgumentException(REDIRECT_URI + " must end with /auth/callback");
		}
		Set<String> allowedSubjects = parseAllowedSubjects(required(environment, ALLOWED_SUBJECTS));
		return new AdminOidcConfiguration(issuer, discoveryUri, clientId, clientSecret,
				redirectUri, allowedSubjects);
	}

	/** @return the exact configured OpenID Connect issuer */
	public URI issuer() {
		return issuer;
	}

	/** @return provider metadata URL used by the central server */
	public URI discoveryUri() {
		return discoveryUri;
	}

	/** @return registered confidential-client identifier */
	public String clientId() {
		return clientId;
	}

	/** @return registered confidential-client secret */
	public String clientSecret() {
		return clientSecret;
	}

	/** @return externally visible callback URI registered with the identity provider */
	public URI redirectUri() {
		return redirectUri;
	}

	/** @return immutable set of authorized OIDC subject identifiers */
	public Set<String> allowedSubjects() {
		return allowedSubjects;
	}

	/** @return whether the session cookie must be marked Secure */
	public boolean secureCookies() {
		return "https".equalsIgnoreCase(redirectUri.getScheme());
	}

	private static String required(Map<String, String> environment, String name) {
		String value = environment.get(name);
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("Required OIDC setting " + name + " is missing");
		}
		return value.strip();
	}

	private static URI parseUri(
			String value, String name, boolean allowLoopbackHttp, boolean allowComposeProviderHttp) {
		try {
			URI uri = URI.create(value);
			String scheme = uri.getScheme();
			boolean https = scheme != null && scheme.equalsIgnoreCase("https");
			boolean http = scheme != null && scheme.equalsIgnoreCase("http");
			boolean loopbackHttpHost = allowLoopbackHttp && uri.getHost() != null
					&& isLoopbackHost(uri.getHost());
			boolean composeHttpHost = allowComposeProviderHttp && uri.getHost() != null
					&& uri.getHost().equalsIgnoreCase("pocket-id")
					&& (uri.getPort() == 1411 || uri.getPort() == -1);
			boolean allowedHttpHost = loopbackHttpHost || composeHttpHost;
			if (!uri.isAbsolute() || uri.getHost() == null || (!https && !http)
					|| uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
					|| http && !allowedHttpHost) {
				throw new IllegalArgumentException(name + " must be an absolute HTTPS URL"
						+ " (HTTP is allowed only for loopback testing or the Compose pocket-id service)");
			}
			return uri;
		} catch (IllegalArgumentException exception) {
			if (exception.getMessage() != null && exception.getMessage().startsWith(name + " ")) {
				throw exception;
			}
			throw new IllegalArgumentException(name + " is not a valid URL", exception);
		}
	}

	static boolean isLoopbackHost(String host) {
		if (host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("[::1]")
				|| host.equals("::1")) {
			return true;
		}
		if (!host.matches("127(?:\\.[0-9]{1,3}){3}")) {
			return false;
		}
		return Arrays.stream(host.split("\\.")).skip(1)
				.allMatch(octet -> Integer.parseInt(octet) <= 255);
	}

	private static Set<String> parseAllowedSubjects(String value) {
		Set<String> subjects = new LinkedHashSet<>();
		for (String subject : value.split(",", -1)) {
			String trimmed = subject.strip();
			if (trimmed.isEmpty() || trimmed.length() > 255
					|| trimmed.chars().anyMatch(Character::isISOControl)) {
				throw new IllegalArgumentException(ALLOWED_SUBJECTS
						+ " must contain comma-separated non-empty OIDC subjects of at most 255 characters");
			}
			subjects.add(trimmed);
		}
		return subjects;
	}

	private static boolean containsControlCharacters(String value) {
		return value.chars().anyMatch(Character::isISOControl);
	}
}