package eu.hexasis.baseline.protocol;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Maps standard Unicode emojis to pinned Twemoji artwork and validates the resulting inline markers. */
public final class UnicodeEmoji {
	private static final String IMAGE_BASE =
			"https://cdn.jsdelivr.net/gh/jdecked/twemoji@16.0.1/assets/72x72/";
	private static final Pattern IMAGE_PATH = Pattern.compile(
			"/gh/jdecked/twemoji@16\\.0\\.1/assets/72x72/([0-9a-f]{1,6}(?:-[0-9a-f]{1,6})*)\\.png");
	private static final Pattern IMAGE_FRAGMENT = Pattern.compile("baseline-emoji=([0-9a-f]{1,6}(?:-[0-9a-f]{1,6})*)");
	private static final Pattern LABEL = Pattern.compile(":[A-Za-z0-9_+-]{1,64}:");

	private UnicodeEmoji() {
	}

	/** Returns the pinned Twemoji PNG URL for an emoji, preserving its original code points in a fragment. */
	public static String imageUrl(String unicode) {
		if (unicode == null || unicode.isEmpty()) {
			throw new IllegalArgumentException("Unicode emoji must not be empty");
		}
		int[] codePoints = unicode.codePoints().toArray();
		StringBuilder originalCodePoints = new StringBuilder();
		StringBuilder assetCodePoints = new StringBuilder();
		for (int index = 0; index < codePoints.length; index++) {
			int codePoint = codePoints[index];
			if (!Character.isValidCodePoint(codePoint) || codePoint >= Character.MIN_SURROGATE
					&& codePoint <= Character.MAX_SURROGATE) {
				throw new IllegalArgumentException("Unicode emoji contains an invalid code point");
			}
			if (originalCodePoints.length() > 0) {
				originalCodePoints.append('-');
			}
			originalCodePoints.append(Integer.toHexString(codePoint));
			if (codePoint == 0xFE0F && (index + 1 == codePoints.length || codePoints[index + 1] != 0x200D)) {
				continue;
			}
			if (assetCodePoints.length() > 0) {
				assetCodePoints.append('-');
			}
			assetCodePoints.append(Integer.toHexString(codePoint));
		}
		if (assetCodePoints.isEmpty()) {
			throw new IllegalArgumentException("Unicode emoji has no renderable code points");
		}
		return IMAGE_BASE + assetCodePoints.toString().toLowerCase(Locale.ROOT)
				+ ".png#baseline-emoji=" + originalCodePoints.toString().toLowerCase(Locale.ROOT);
	}

	/** Returns whether a URL is a generated, pinned Twemoji image URL. */
	public static boolean isImageUrl(String url) {
		return unicodeFromImageUrl(url) != null;
	}

	/** Returns whether a readable emoji shortcode links to a generated Twemoji image URL. */
	public static boolean isLink(String label, String url) {
		return label != null && LABEL.matcher(label).matches() && isImageUrl(url);
	}

	/** Returns the original Unicode sequence represented by a validated shortcode image link. */
	public static String unicodeFromImageLink(String label, String url) {
		return isLink(label, url) ? unicodeFromImageUrl(url) : null;
	}

	/** Returns the original Unicode sequence embedded in a generated Twemoji image URL, or null if invalid. */
	public static String unicodeFromImageUrl(String url) {
		if (url == null || url.isBlank()) {
			return null;
		}
		try {
			URI uri = URI.create(url);
			if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
					|| !uri.getHost().equalsIgnoreCase("cdn.jsdelivr.net") || uri.getUserInfo() != null
					|| uri.getPort() != -1 && uri.getPort() != 443 || uri.getRawQuery() != null) {
				return null;
			}
			Matcher path = IMAGE_PATH.matcher(uri.getRawPath());
			Matcher fragment = IMAGE_FRAGMENT.matcher(uri.getRawFragment() == null ? "" : uri.getRawFragment());
			if (!path.matches() || !fragment.matches()) {
				return null;
			}
			List<Integer> originalPoints = parseCodePoints(fragment.group(1));
			if (!assetPath(originalPoints).equals(path.group(1))) {
				return null;
			}
			StringBuilder unicode = new StringBuilder();
			originalPoints.forEach(unicode::appendCodePoint);
			return unicode.toString();
		} catch (IllegalArgumentException exception) {
			return null;
		}
	}

	/** Returns the original hexadecimal code-point ID from a validated Twemoji URL, or null if invalid. */
	public static String idFromImageUrl(String url) {
		if (unicodeFromImageUrl(url) == null) {
			return null;
		}
		Matcher fragment = IMAGE_FRAGMENT.matcher(URI.create(url).getRawFragment());
		return fragment.matches() ? fragment.group(1) : null;
	}

	private static String assetPath(List<Integer> codePoints) {
		StringBuilder asset = new StringBuilder();
		for (int index = 0; index < codePoints.size(); index++) {
			int codePoint = codePoints.get(index);
			if (codePoint == 0xFE0F && (index + 1 == codePoints.size() || codePoints.get(index + 1) != 0x200D)) {
				continue;
			}
			if (!asset.isEmpty()) {
				asset.append('-');
			}
			asset.append(Integer.toHexString(codePoint));
		}
		return asset.toString();
	}

	private static List<Integer> parseCodePoints(String value) {
		List<Integer> codePoints = new ArrayList<>();
		for (String part : value.split("-")) {
			int codePoint = Integer.parseInt(part, 16);
			if (!Character.isValidCodePoint(codePoint) || codePoint >= Character.MIN_SURROGATE
					&& codePoint <= Character.MAX_SURROGATE) {
				throw new IllegalArgumentException("Twemoji URL contains an invalid code point");
			}
			codePoints.add(codePoint);
		}
		return List.copyOf(codePoints);
	}
}