package eu.hexasis.baseline.client.chat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fetches bounded Open Graph metadata for links in chat. */
public final class ChatLinkPreviews {
	private static final int MAX_HTML_BYTES = 1024 * 1024;
	private static final int MAX_METADATA_URL_LENGTH = 4096;
	private static final int MAX_REDIRECTS = 3;
	private static final int MAX_ENTRIES = 50;
	private static final int DOWNLOAD_THREAD_COUNT = 4;
	private static final long FAILURE_RETRY_MILLIS = TimeUnit.MINUTES.toMillis(1);
	private static final Pattern META_TAG = Pattern.compile("<meta\\b[^>]*>", Pattern.CASE_INSENSITIVE);
	private static final Pattern ATTRIBUTE = Pattern.compile(
			"([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
	private static final Pattern TITLE_TAG = Pattern.compile(
			"<title\\b[^>]*>(.*?)</title\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern HTML_ENTITY = Pattern.compile(
			"&(?:amp|quot|apos|lt|gt|nbsp|#\\d+|#x[0-9a-f]+);", Pattern.CASE_INSENSITIVE);
	private static final Pattern JSON_PROPERTY = Pattern.compile(
			"\"%s\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
	private static final Pattern YOUTUBE_VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{6,20}");
	private static final Set<String> PENDING = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static final ChatSessionLruCache<String, CacheEntry> CACHE =
			new ChatSessionLruCache<>(MAX_ENTRIES);
	private static final ThreadPoolExecutor DOWNLOADS = new ThreadPoolExecutor(
			DOWNLOAD_THREAD_COUNT, DOWNLOAD_THREAD_COUNT, 0L, TimeUnit.MILLISECONDS,
			new ArrayBlockingQueue<>(64), runnable -> {
				Thread thread = new Thread(runnable, "Baseline chat link previews");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());

	private ChatLinkPreviews() {
	}

	public static ChatLinkPreview get(String url) {
		if (url == null || url.isBlank()) {
			return null;
		}
		synchronized (CACHE) {
			CacheEntry entry = CACHE.get(url);
			if (entry != null && (entry.preview() != null
					|| System.currentTimeMillis() - entry.failedAt() < FAILURE_RETRY_MILLIS)) {
				return entry.preview();
			}
			CACHE.remove(url);
		}
		request(url);
		synchronized (CACHE) {
			CacheEntry entry = CACHE.get(url);
			return entry == null ? null : entry.preview();
		}
	}

	public static boolean isLoading(String url) {
		if (!isHttpUrl(url)) {
			return false;
		}
		synchronized (CACHE) {
			if (CACHE.containsKey(url)) {
				return false;
			}
		}
		request(url);
		return PENDING.contains(url);
	}

	private static void request(String url) {
		if (!isHttpUrl(url)) {
			return;
		}
		synchronized (CACHE) {
			if (CACHE.containsKey(url) || !PENDING.add(url)) {
				return;
			}
		}
		try {
			DOWNLOADS.execute(() -> {
				ChatLinkPreview preview = null;
				try {
					preview = fetch(url);
				} catch (IOException | RuntimeException exception) {
					System.getLogger(ChatLinkPreviews.class.getName()).log(
							System.Logger.Level.DEBUG, "Could not load chat link preview ("
									+ exception.getClass().getSimpleName() + ").");
				} finally {
					completeRequest(url, preview);
				}
			});
		} catch (java.util.concurrent.RejectedExecutionException exception) {
			completeRequest(url, null);
			System.getLogger(ChatLinkPreviews.class.getName()).log(
					System.Logger.Level.WARNING, "Chat link preview download queue is full.");
		}
	}

	private static void completeRequest(String url, ChatLinkPreview preview) {
		synchronized (CACHE) {
			CACHE.put(url, preview == null
					? new CacheEntry(null, System.currentTimeMillis())
					: new CacheEntry(preview, 0));
			PENDING.remove(url);
		}
	}

	private static ChatLinkPreview fetch(String value) throws IOException {
		String videoId = youtubeVideoId(value);
		if (videoId != null) {
			ChatLinkPreview youtubePreview = fetchYoutubePreview(value, videoId);
			if (youtubePreview != null) {
				return youtubePreview;
			}
		}
		FetchedDocument document = fetchDocument(
				value, "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1", "text/html", MAX_HTML_BYTES);
		return document == null ? null : parseHtml(document.body(), document.uri());
	}

	private static ChatLinkPreview fetchYoutubePreview(String videoUrl, String videoId) throws IOException {
		String oEmbedUrl = "https://www.youtube.com/oembed?url="
				+ URLEncoder.encode(videoUrl, StandardCharsets.UTF_8) + "&format=json";
		FetchedDocument document = fetchDocument(oEmbedUrl, "application/json", "application/json", 64 * 1024);
		return document == null ? null : parseYoutubeOembed(document.body(), videoId);
	}

	private static FetchedDocument fetchDocument(
			String value, String accept, String expectedContentType, int maximumBytes) throws IOException {
		URI uri;
		try {
			uri = URI.create(value);
		} catch (IllegalArgumentException exception) {
			throw new IOException("Invalid link URL.", exception);
		}
		byte[] body = null;
		for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
			ChatImageCache.validateRemoteUri(uri);
			URLConnection connection = uri.toURL().openConnection();
			if (!(connection instanceof HttpURLConnection http)) {
				throw new IOException("Unsupported link URL protocol.");
			}
			http.setInstanceFollowRedirects(false);
			http.setUseCaches(false);
			http.setConnectTimeout(5_000);
			http.setReadTimeout(5_000);
			http.setRequestProperty("User-Agent",
					"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
							+ "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
			http.setRequestProperty("Accept", accept);
			try {
				int status = http.getResponseCode();
				if (status >= 300 && status < 400) {
					String location = http.getHeaderField("Location");
					if (location == null || redirect == MAX_REDIRECTS) {
						throw new IOException("Link preview redirected too many times.");
					}
					uri = uri.resolve(location);
					continue;
				}
				if (status < 200 || status >= 300) {
					throw new IOException("Link preview server returned HTTP " + status + ".");
				}
				String contentType = http.getContentType();
				if (contentType == null
						|| !contentType.toLowerCase(Locale.ROOT).startsWith(expectedContentType)) {
					return null;
				}
				if (http.getContentLength() > maximumBytes) {
					throw new IOException("Link preview response exceeds the download size limit.");
				}
				try (InputStream input = http.getInputStream()) {
					body = readLimited(input, maximumBytes);
				}
				break;
			} finally {
				http.disconnect();
			}
		}
		if (body == null) {
			return null;
		}
		return new FetchedDocument(new String(body, StandardCharsets.UTF_8), uri);
	}

	private static Map<String, String> parseMetadata(String html) {
		Map<String, String> metadata = new HashMap<>();
		Matcher tags = META_TAG.matcher(html);
		while (tags.find()) {
			Map<String, String> attributes = new HashMap<>();
			Matcher values = ATTRIBUTE.matcher(tags.group());
			while (values.find()) {
				String value = values.group(2) != null ? values.group(2)
						: values.group(3) != null ? values.group(3) : values.group(4);
				attributes.put(values.group(1).toLowerCase(Locale.ROOT), decodeEntities(value));
			}
			String key = firstNonBlank(attributes.get("property"), attributes.get("name"));
			String content = attributes.get("content");
			if (key != null && content != null) {
				metadata.putIfAbsent(key.toLowerCase(Locale.ROOT), content);
			}
		}
		return metadata;
	}

	private static String titleFromHtml(String html) {
		Matcher matcher = TITLE_TAG.matcher(html);
		return matcher.find() ? decodeEntities(matcher.group(1).replaceAll("<[^>]*>", " ").strip()) : null;
	}

	private static String youtubeVideoId(String value) {
		URI uri;
		try {
			uri = URI.create(value);
		} catch (IllegalArgumentException exception) {
			return null;
		}
		String host = uri.getHost();
		if (host == null) {
			return null;
		}
		host = host.toLowerCase(Locale.ROOT);
		String videoId = null;
		if ("youtu.be".equals(host)) {
			videoId = uri.getPath().substring(1);
		} else if ("youtube.com".equals(host) || "www.youtube.com".equals(host)
				|| "m.youtube.com".equals(host) || "music.youtube.com".equals(host)) {
			if ("/watch".equals(uri.getPath())) {
				for (String parameter : uri.getRawQuery() == null ? new String[0] : uri.getRawQuery().split("&")) {
					if (parameter.startsWith("v=")) {
						videoId = parameter.substring(2);
						break;
					}
				}
			} else if (uri.getPath() != null) {
				String[] segments = uri.getPath().split("/");
				if (segments.length == 3 && ("shorts".equals(segments[1])
						|| "embed".equals(segments[1]) || "live".equals(segments[1]))) {
					videoId = segments[2];
				}
			}
		}
		return videoId != null && YOUTUBE_VIDEO_ID.matcher(videoId).matches() ? videoId : null;
	}

	static ChatLinkPreview parseYoutubeOembed(String json, String videoId) {
		String title = jsonString(json, "title");
		String author = jsonString(json, "author_name");
		if (title == null || title.isBlank()) {
			return null;
		}
		return new ChatLinkPreview(limit(title, 160), limit(author, 300), "YouTube",
				"https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg");
	}

	private static String jsonString(String json, String property) {
		Matcher matcher = Pattern.compile(String.format(Locale.ROOT,
				JSON_PROPERTY.pattern(), Pattern.quote(property))).matcher(json);
		return matcher.find() ? decodeJsonString(matcher.group(1)) : null;
	}

	private static String decodeJsonString(String value) {
		StringBuilder decoded = new StringBuilder(value.length());
		for (int index = 0; index < value.length(); index++) {
			char character = value.charAt(index);
			if (character != '\\' || index + 1 >= value.length()) {
				decoded.append(character);
				continue;
			}
			char escaped = value.charAt(++index);
			switch (escaped) {
				case '"', '\\', '/' -> decoded.append(escaped);
				case 'b' -> decoded.append('\b');
				case 'f' -> decoded.append('\f');
				case 'n' -> decoded.append('\n');
				case 'r' -> decoded.append('\r');
				case 't' -> decoded.append('\t');
				case 'u' -> {
					if (index + 4 >= value.length()) {
						return null;
					}
					try {
						decoded.append((char) Integer.parseInt(value.substring(index + 1, index + 5), 16));
					} catch (NumberFormatException exception) {
						return null;
					}
					index += 4;
				}
				default -> decoded.append(escaped);
			}
		}
		return decoded.toString();
	}

	private static String absoluteHttpUrl(URI page, String value) {
		if (value == null || value.isBlank() || value.length() > MAX_METADATA_URL_LENGTH) {
			return null;
		}
		try {
			URI uri = page.resolve(value.strip());
			return isHttpUrl(uri.toString()) ? uri.toString() : null;
		} catch (IllegalArgumentException exception) {
			return null;
		}
	}

	private static boolean isHttpUrl(String value) {
		try {
			URI uri = URI.create(value);
			return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
					&& uri.getHost() != null && uri.getUserInfo() == null;
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private static String firstNonBlank(String... values) {
		for (String value : values) {
			if (value != null && !value.isBlank()) {
				return value.strip();
			}
		}
		return null;
	}

	private static String limit(String value, int maximumLength) {
		if (value == null) {
			return null;
		}
		value = value.strip().replaceAll("[\\r\\n\\t]+", " ");
		if (value.length() <= maximumLength) {
			return value;
		}
		return value.substring(0, maximumLength - 3).stripTrailing() + "...";
	}

	private static String decodeEntities(String value) {
		Matcher matcher = HTML_ENTITY.matcher(value);
		StringBuffer result = new StringBuffer();
		while (matcher.find()) {
			String entity = matcher.group().toLowerCase(Locale.ROOT);
			String replacement;
			try {
				replacement = switch (entity) {
					case "&amp;" -> "&";
					case "&quot;" -> "\"";
					case "&apos;", "&#39;" -> "'";
					case "&lt;" -> "<";
					case "&gt;" -> ">";
					case "&nbsp;" -> String.valueOf((char) 160);
					default -> {
						int radix = entity.startsWith("&#x") ? 16 : 10;
						int start = entity.startsWith("&#x") ? 3 : 2;
						yield new String(Character.toChars(
								Integer.parseInt(entity.substring(start, entity.length() - 1), radix)));
					}
				};
			} catch (IllegalArgumentException exception) {
				replacement = entity;
			}
			matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
		}
		matcher.appendTail(result);
		return result.toString();
	}

	private static byte[] readLimited(InputStream input, int maximumBytes) throws IOException {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		int total = 0;
		int count;
		while ((count = input.read(buffer)) != -1) {
			total += count;
			if (total > maximumBytes) {
				throw new IOException("Link preview page exceeds the download size limit.");
			}
			output.write(buffer, 0, count);
		}
		return output.toByteArray();
	}

	static ChatLinkPreview parseHtml(String html, URI pageUri) {
		Map<String, String> metadata = parseMetadata(html);
		String title = firstNonBlank(metadata.get("og:title"), metadata.get("twitter:title"),
				titleFromHtml(html), pageUri.getHost());
		String description = firstNonBlank(metadata.get("og:description"), metadata.get("twitter:description"),
				metadata.get("description"));
		String siteName = firstNonBlank(metadata.get("og:site_name"), pageUri.getHost());
		String imageUrl = absoluteHttpUrl(pageUri, firstNonBlank(
				metadata.get("og:image"), metadata.get("og:image:secure_url"),
				metadata.get("twitter:image"), metadata.get("twitter:image:src")));
		if (title == null && description == null && imageUrl == null) {
			return null;
		}
		return new ChatLinkPreview(limit(title, 160), limit(description, 300),
				limit(siteName, 80), imageUrl);
	}

	private record FetchedDocument(String body, URI uri) {
	}

	private record CacheEntry(ChatLinkPreview preview, long failedAt) {
	}
}
