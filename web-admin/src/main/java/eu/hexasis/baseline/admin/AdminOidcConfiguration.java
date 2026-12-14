package eu.hexasis.baseline.admin;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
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
	private static final String ALLOWED_GROUPS = "ADMIN_OIDC_ALLOWED_GROUPS";

	private final URI issuer;
	private final URI discoveryUri;
	private final String clientId;
	private final String clientSecret;
	private final URI redirectUri;
	private final Set<String> allowedGroups;

	private AdminOidcConfiguration(
			URI issuer, URI discoveryUri, String clientId, String clientSecret,
			URI redirectUri, Set<String> allowedGroups) {
		this.issuer = issuer;
		this.discoveryUri = discoveryUri;
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.redirectUri = redirectUri;
		this.allowedGroups = Set.copyOf(allowedGroups);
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
		Set<String> allowedGroups = parseAllowedGroups(required(environment, ALLOWED_GROUPS));
		return new AdminOidcConfiguration(issuer, discoveryUri, clientId, clientSecret,
				redirectUri, allowedGroups);
	}

	/**
	 * Reads OIDC settings from a dotenv file, with process environment values taking precedence.
	 *
	 * @param envFile dotenv file to read when present
	 * @param environment process environment values
	 * @return validated OIDC configuration
	 * @throws IOException if the dotenv file cannot be read
	 * @throws IllegalArgumentException if a required value is missing or invalid
	 */
	public static AdminOidcConfiguration fromEnvironmentFile(
			Path envFile, Map<String, String> environment) throws IOException {
		if (envFile == null || environment == null) {
			throw new IllegalArgumentException("OIDC environment file and values are required");
		}
		Map<String, String> values = new LinkedHashMap<>();
		if (Files.exists(envFile)) {
			for (String line : Files.readAllLines(envFile)) {
				String entry = line.strip();
				if (entry.isEmpty() || entry.startsWith("#")) {
					continue;
				}
				int separator = entry.indexOf('=');
				if (separator <= 0 || entry.substring(0, separator).isBlank()) {
					throw new IllegalArgumentException("Invalid .env entry");
				}
				String key = entry.substring(0, separator).strip();
				String value = entry.substring(separator + 1).strip();
				if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
					value = value.substring(1, value.length() - 1);
				} else if (value.length() >= 2 && value.startsWith("'") && value.endsWith("'")) {
					value = value.substring(1, value.length() - 1);
				}
				values.put(key, value);
			}
		}
		values.putAll(environment);
		return fromEnvironment(values);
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

	/** @return immutable set of authorized Pocket ID group names */
	public Set<String> allowedGroups() {
		return allowedGroups;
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

	private static Set<String> parseAllowedGroups(String value) {
		Set<String> groups = new LinkedHashSet<>();
		for (String group : value.split(",", -1)) {
			String trimmed = group.strip();
			if (trimmed.isEmpty() || trimmed.length() > 255
					|| trimmed.chars().anyMatch(Character::isISOControl)) {
				throw new IllegalArgumentException(ALLOWED_GROUPS
						+ " must contain comma-separated non-empty Pocket ID group names of at most 255 characters");
			}
			groups.add(trimmed);
		}
		return groups;
	}

	private static boolean containsControlCharacters(String value) {
		return value.chars().anyMatch(Character::isISOControl);
	}
}