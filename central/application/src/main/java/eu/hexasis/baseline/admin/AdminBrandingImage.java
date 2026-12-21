package eu.hexasis.baseline.admin;

import java.net.URI;
import java.util.Locale;

/** Validates the image URL shared by the Central web panel's favicon and header logo. */
public final class AdminBrandingImage {
	public static final String DEFAULT_URL = "./assets/favicon.png";

	private AdminBrandingImage() {
	}

	/**
	 * Normalizes a same-origin path or an absolute HTTP(S) URL for use as the panel branding image.
	 *
	 * @param value configured image URL, or null/blank to use the bundled default
	 * @return a validated, trimmed image URL
	 * @throws IllegalArgumentException if the URL is malformed or uses an unsupported scheme
	 */
	public static String normalizeUrl(String value) {
		if (value == null || value.isBlank()) {
			return DEFAULT_URL;
		}
		String normalized = value.strip();
		if (normalized.length() > 2048) {
			throw new IllegalArgumentException("Web panel logo URL must not exceed 2048 characters");
		}
		URI uri;
		try {
			uri = URI.create(normalized);
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("Web panel logo URL is invalid", exception);
		}
		if (uri.getRawFragment() != null || uri.getRawPath() == null || uri.getRawPath().isEmpty()) {
			throw new IllegalArgumentException("Web panel logo URL must identify an image path without a fragment");
		}
		if (uri.isAbsolute()) {
			String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
			if ((!scheme.equals("http") && !scheme.equals("https"))
					|| uri.getHost() == null || uri.getRawUserInfo() != null) {
				throw new IllegalArgumentException("Web panel logo URL must use HTTP(S) without credentials");
			}
		} else if (uri.getRawAuthority() != null || !uri.getRawPath().startsWith("/")
				&& !uri.getRawPath().startsWith("./") || hasParentPathSegment(uri.getRawPath())) {
			throw new IllegalArgumentException("Web panel logo URL must be a same-origin path or an absolute HTTP(S) URL");
		}
		return uri.toASCIIString();
	}

	/**
	 * Returns the Content Security Policy image source needed for a validated branding URL.
	 *
	 * @param value validated or normalizable branding image URL
	 * @return {@code 'self'} for same-origin images, otherwise the URL's exact HTTP(S) origin
	 */
	public static String contentSecurityPolicySource(String value) {
		URI uri = URI.create(normalizeUrl(value));
		if (!uri.isAbsolute()) {
			return "'self'";
		}
		return uri.getScheme().toLowerCase(Locale.ROOT) + "://" + uri.getRawAuthority();
	}

	private static boolean hasParentPathSegment(String path) {
		for (String segment : path.split("/")) {
			if (segment.equals("..")) {
				return true;
			}
		}
		return false;
	}
}