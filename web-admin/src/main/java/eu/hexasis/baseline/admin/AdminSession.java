package eu.hexasis.baseline.admin;

/** An authenticated operator session held by the admin server.
 *
 * @param sessionId opaque cookie value used to look up this server-side session
 * @param subject verified OIDC subject of the authenticated operator
 * @param csrfToken session-specific secret required for state-changing requests
 * @param idleExpiresAtMillis time when the session expires without further activity
 * @param absoluteExpiresAtMillis hard session expiration time
 * @param viewer whether this session has read-only viewer access
 */
public record AdminSession(
		String sessionId,
		String subject,
		String csrfToken,
		long idleExpiresAtMillis,
		long absoluteExpiresAtMillis,
		boolean viewer) {
}