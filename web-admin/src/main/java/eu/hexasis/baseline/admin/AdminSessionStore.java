package eu.hexasis.baseline.admin;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

final class AdminSessionStore {
	private static final int TOKEN_BYTES = 32;
	private static final int MAX_SESSIONS = 4096;
	private static final int MAX_PENDING_LOGINS = 1024;
	private static final long PENDING_LOGIN_LIFETIME_MILLIS = 5 * 60 * 1000L;
	private static final long SESSION_IDLE_LIFETIME_MILLIS = 30 * 60 * 1000L;
	private static final long SESSION_ABSOLUTE_LIFETIME_MILLIS = 12 * 60 * 60 * 1000L;
	private final SecureRandom random = new SecureRandom();
	private final Map<String, PendingOidcLogin> pendingLogins = new HashMap<>();
	private final Map<String, AdminSession> sessions = new HashMap<>();

	synchronized String createPendingLogin(String state, String nonce, String codeVerifier) {
		long now = System.currentTimeMillis();
		pendingLogins.entrySet().removeIf(entry -> entry.getValue().expiresAtMillis() <= now);
		if (pendingLogins.size() >= MAX_PENDING_LOGINS) {
			throw new IllegalStateException("Too many pending admin sign-in requests");
		}
		pendingLogins.put(state, new PendingOidcLogin(
				nonce, codeVerifier, now + PENDING_LOGIN_LIFETIME_MILLIS));
		return state;
	}

	synchronized PendingOidcLogin consumePendingLogin(String state) {
		if (state == null) {
			return null;
		}
		PendingOidcLogin pendingLogin = pendingLogins.remove(state);
		if (pendingLogin == null || pendingLogin.expiresAtMillis() <= System.currentTimeMillis()) {
			return null;
		}
		return pendingLogin;
	}

	synchronized void removePendingLogin(String state) {
		if (state != null) {
			pendingLogins.remove(state);
		}
	}

	synchronized AdminSession createSession(String subject, boolean viewer) {
		long now = System.currentTimeMillis();
		sessions.entrySet().removeIf(entry -> isExpired(entry.getValue(), now));
		if (sessions.size() >= MAX_SESSIONS) {
			throw new IllegalStateException("Too many active admin sessions");
		}
		long absoluteExpiry = now + SESSION_ABSOLUTE_LIFETIME_MILLIS;
		AdminSession session = new AdminSession(
				newToken(), subject, newToken(), now + SESSION_IDLE_LIFETIME_MILLIS, absoluteExpiry, viewer);
		sessions.put(session.sessionId(), session);
		return session;
	}

	synchronized Optional<AdminSession> findSession(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			return Optional.empty();
		}
		AdminSession session = sessions.get(sessionId);
		long now = System.currentTimeMillis();
		if (session == null) {
			return Optional.empty();
		}
		if (isExpired(session, now)) {
			sessions.remove(sessionId);
			return Optional.empty();
		}
		AdminSession refreshedSession = new AdminSession(session.sessionId(), session.subject(), session.csrfToken(),
				Math.min(now + SESSION_IDLE_LIFETIME_MILLIS, session.absoluteExpiresAtMillis()),
				session.absoluteExpiresAtMillis(), session.viewer());
		sessions.put(sessionId, refreshedSession);
		return Optional.of(refreshedSession);
	}

	synchronized void logout(String sessionId) {
		if (sessionId != null) {
			sessions.remove(sessionId);
		}
	}

	static int sessionCookieMaxAgeSeconds() {
		return (int) (SESSION_ABSOLUTE_LIFETIME_MILLIS / 1000);
	}

	private boolean isExpired(AdminSession session, long now) {
		return session.idleExpiresAtMillis() <= now || session.absoluteExpiresAtMillis() <= now;
	}

	private String newToken() {
		byte[] token = new byte[TOKEN_BYTES];
		random.nextBytes(token);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
	}
}