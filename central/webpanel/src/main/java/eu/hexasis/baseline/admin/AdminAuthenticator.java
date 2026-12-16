package eu.hexasis.baseline.admin;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;

/** Authenticates admin-panel operators and manages their server-side sessions. */
public interface AdminAuthenticator {
	/**
	 * Returns the configured issuer used to validate optional authorization-response issuer values.
	 *
	 * @return configured OpenID Connect issuer
	 */
	URI issuer();

	/**
	 * Creates a one-time authorization request and returns its identity-provider URL.
	 *
	 * @return authorization URL for the browser to visit
	 * @throws IOException if provider metadata cannot be loaded
	 */
	URI authorizationUri() throws IOException;

	/**
	 * Exchanges and validates an authorization response, then creates a session for a member of an allowed group.
	 *
	 * @param authorizationCode one-time code returned by the identity provider
	 * @param state state value returned by the identity provider
	 * @return newly created server-side session
	 * @throws IOException if the token exchange or ID-token validation fails
	 * @throws SecurityException if state, token claims, or the allowed-group check fails
	 */
	AdminSession completeLogin(String authorizationCode, String state) throws IOException;

	/**
	 * Removes a pending authorization request when the identity provider reports a login error.
	 *
	 * @param state state value returned with the error
	 */
	void cancelLogin(String state);

	/**
	 * Finds and refreshes a valid session using the presented opaque session identifier.
	 *
	 * @param sessionId opaque cookie value, or null when no session cookie was sent
	 * @return valid session, or empty when the identifier is missing, expired, or unknown
	 */
	Optional<AdminSession> findSession(String sessionId);

	/**
	 * Invalidates the supplied server-side session identifier.
	 *
	 * @param sessionId opaque cookie value to invalidate
	 */
	void logout(String sessionId);

	/**
	 * Determines whether session cookies must carry the {@code Secure} attribute.
	 *
	 * @return {@code true} when cookies must be sent only over secure connections
	 */
	boolean secureCookies();
}