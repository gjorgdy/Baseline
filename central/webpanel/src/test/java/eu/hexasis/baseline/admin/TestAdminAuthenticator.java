package eu.hexasis.baseline.admin;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;

final class TestAdminAuthenticator implements AdminAuthenticator {
	static final String SESSION_ID = "A".repeat(43);
	static final String CSRF_TOKEN = "B".repeat(43);
	static final String OIDC_STATE = "C".repeat(43);
	static final String VIEWER_SESSION_ID = "D".repeat(43);
	private static final AdminSession SESSION = new AdminSession(
			SESSION_ID, "test-operator-subject", CSRF_TOKEN, Long.MAX_VALUE, Long.MAX_VALUE, false);
	private static final AdminSession VIEWER_SESSION = new AdminSession(
			VIEWER_SESSION_ID, "test-viewer-subject", CSRF_TOKEN, Long.MAX_VALUE, Long.MAX_VALUE, true);
	private final boolean allowAnySession;
	private final boolean secureCookies;
	private final AdminSession session;
	private volatile boolean loggedOut;

	TestAdminAuthenticator() {
		this(true, false);
	}

	TestAdminAuthenticator(boolean allowAnySession) {
		this(allowAnySession, false);
	}

	TestAdminAuthenticator(boolean allowAnySession, boolean secureCookies) {
		this(allowAnySession, secureCookies, false);
	}

	TestAdminAuthenticator(boolean allowAnySession, boolean secureCookies, boolean viewer) {
		this.allowAnySession = allowAnySession;
		this.secureCookies = secureCookies;
		session = viewer ? VIEWER_SESSION : SESSION;
	}

	@Override
	public URI issuer() {
		return URI.create("https://identity.example.test");
	}

	@Override
	public URI authorizationUri() {
		return URI.create("https://identity.example.test/authorize?state=" + OIDC_STATE);
	}

	@Override
	public AdminSession completeLogin(String authorizationCode, String state) throws IOException {
		if (authorizationCode == null || state == null) {
			throw new SecurityException("Missing OIDC response values");
		}
		return session;
	}

	@Override
	public void cancelLogin(String state) {
	}

	@Override
	public Optional<AdminSession> findSession(String sessionId) {
		if (loggedOut) {
			return Optional.empty();
		}
		return allowAnySession || session.sessionId().equals(sessionId) ? Optional.of(session) : Optional.empty();
	}

	@Override
	public void logout(String sessionId) {
		if (session.sessionId().equals(sessionId)) {
			loggedOut = true;
		}
	}

	@Override
	public boolean secureCookies() {
		return secureCookies;
	}
}