package eu.hexasis.baseline.central;

/** Normalizes and matches the resource path accepted by the relay WebSocket endpoint. */
final class WebSocketPath {
	static final String DEFAULT_PATH = "/baseline";
	private static final int MAX_LENGTH = 128;

	private WebSocketPath() {
	}

	static String normalize(String value) {
		if (value == null) {
			throw new IllegalArgumentException("WebSocket path is required");
		}
		String path = value.strip();
		if (path.isEmpty() || path.equals("/")) {
			return "/";
		}
		if (!path.startsWith("/")) {
			path = "/" + path;
		}
		if (path.length() > MAX_LENGTH
				|| !path.matches("/(?:[A-Za-z0-9._~-]+(?:/[A-Za-z0-9._~-]+)*/?)")) {
			throw new IllegalArgumentException(
					"WebSocket path must use URL path segments without spaces, query strings, or fragments");
		}
		for (String segment : path.substring(1).split("/")) {
			if (segment.equals(".") || segment.equals("..")) {
				throw new IllegalArgumentException("WebSocket path cannot contain dot segments");
			}
		}
		return path;
	}

	static boolean matches(String configuredPath, String resourceDescriptor) {
		if (resourceDescriptor == null) {
			return false;
		}
		String requestPath = resourceDescriptor;
		int queryStart = requestPath.indexOf('?');
		if (queryStart >= 0) {
			requestPath = requestPath.substring(0, queryStart);
		}
		return normalize(configuredPath).equals(requestPath);
	}
}