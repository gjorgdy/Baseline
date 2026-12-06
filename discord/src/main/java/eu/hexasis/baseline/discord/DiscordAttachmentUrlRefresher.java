package eu.hexasis.baseline.discord;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DiscordAttachmentUrlRefresher {
	private static final URI REFRESH_ENDPOINT = URI.create(
			"https://discord.com/api/v10/attachments/refresh-urls");
	private static final Pattern DISCORD_ATTACHMENT_URL = Pattern.compile(
			"https?://(?:cdn\\.discordapp\\.com|media\\.discordapp\\.net)/attachments/[^\\s<>\\\"']+",
			Pattern.CASE_INSENSITIVE);
	private static final String CDN_HOST = "cdn.discordapp.com";
	private static final String MEDIA_HOST = "media.discordapp.net";
	private static final int MAX_URLS_PER_REQUEST = 50;
	private static final Gson GSON = new Gson();

	private final String botToken;
	private final HttpClient httpClient;
	private final URI endpoint;

	DiscordAttachmentUrlRefresher(String botToken) {
		this(botToken, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build(), REFRESH_ENDPOINT);
	}

	DiscordAttachmentUrlRefresher(String botToken, HttpClient httpClient, URI endpoint) {
		this.botToken = botToken;
		this.httpClient = httpClient;
		this.endpoint = endpoint;
	}

	DiscordAttachmentRefreshResult refreshRawGifLinks(String message) {
		if (message == null || message.isBlank()) {
			return new DiscordAttachmentRefreshResult(message, List.of());
		}

		Map<String, String> refreshedUrls = refreshableUrls(message);
		if (refreshedUrls.isEmpty()) {
			return new DiscordAttachmentRefreshResult(message, List.of());
		}

		Matcher matcher = DISCORD_ATTACHMENT_URL.matcher(message);
		StringBuilder refreshedMessage = new StringBuilder(message.length());
		List<String> mediaUrls = new ArrayList<>();
		int copiedThrough = 0;
		while (matcher.find()) {
			int urlEnd = trimTrailingPunctuation(message, matcher.end());
			String originalUrl = message.substring(matcher.start(), urlEnd);
			String refreshedUrl = refreshedUrls.get(originalUrl);
			if (refreshedUrl == null) {
				continue;
			}
			refreshedMessage.append(message, copiedThrough, matcher.start());
			mediaUrls.add(refreshedUrl);
			copiedThrough = urlEnd;
		}
		if (copiedThrough == 0) {
			return new DiscordAttachmentRefreshResult(message, List.of());
		}
		String messageWithoutResolvedLinks = refreshedMessage.append(message, copiedThrough, message.length())
				.toString()
				.replaceAll("[\\t ]{2,}", " ")
				.replaceAll("[\\t ]+([.,;:!?])", "$1")
				.strip();
		return new DiscordAttachmentRefreshResult(messageWithoutResolvedLinks, mediaUrls);
	}

	private Map<String, String> refreshableUrls(String message) {
		Map<String, String> candidates = new LinkedHashMap<>();
		Matcher matcher = DISCORD_ATTACHMENT_URL.matcher(message);
		while (matcher.find() && candidates.size() < MAX_URLS_PER_REQUEST) {
			int urlEnd = trimTrailingPunctuation(message, matcher.end());
			String url = message.substring(matcher.start(), urlEnd);
			if (isDiscordGifAttachmentUrl(url)) {
				candidates.putIfAbsent(url, url);
			}
		}
		if (candidates.isEmpty()) {
			return Map.of();
		}

		try {
			JsonObject requestBody = new JsonObject();
			JsonArray attachmentUrls = new JsonArray();
			candidates.keySet().forEach(attachmentUrls::add);
			requestBody.add("attachment_urls", attachmentUrls);
			HttpRequest request = HttpRequest.newBuilder(endpoint)
					.timeout(Duration.ofSeconds(3))
					.header("Authorization", "Bot " + botToken)
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(requestBody), StandardCharsets.UTF_8))
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				return Map.of();
			}
			return parseRefreshedUrls(response.body(), candidates.keySet());
		} catch (IOException e) {
			return Map.of();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Map.of();
		} catch (RuntimeException e) {
			return Map.of();
		}
	}

	private static Map<String, String> parseRefreshedUrls(String responseBody, Iterable<String> requestedUrls) {
		Map<String, String> refreshedUrls = new LinkedHashMap<>();
		try {
			JsonArray results = JsonParser.parseString(responseBody).getAsJsonObject()
					.getAsJsonArray("refreshed_urls");
			if (results == null) {
				return Map.of();
			}
			for (var result : results) {
				if (!result.isJsonObject()) {
					continue;
				}
				JsonObject refreshed = result.getAsJsonObject();
				if (refreshed.has("original") && refreshed.has("refreshed")) {
					String originalUrl = refreshed.get("original").getAsString();
					String refreshedUrl = mediaProxyUrl(refreshed.get("refreshed").getAsString());
					if (requestedUrlsContains(requestedUrls, originalUrl) && refreshedUrl != null) {
						refreshedUrls.put(originalUrl, refreshedUrl);
					}
				}
			}
		} catch (RuntimeException e) {
			return Map.of();
		}
		return refreshedUrls;
	}

	private static boolean requestedUrlsContains(Iterable<String> requestedUrls, String url) {
		for (String requestedUrl : requestedUrls) {
			if (requestedUrl.equals(url)) {
				return true;
			}
		}
		return false;
	}

	private static String mediaProxyUrl(String refreshedUrl) {
		try {
			URI uri = URI.create(refreshedUrl);
			if (!isDiscordGifAttachmentUrl(refreshedUrl)) {
				return null;
			}
			if (MEDIA_HOST.equalsIgnoreCase(uri.getHost())) {
				return refreshedUrl;
			}
			int pathStart = refreshedUrl.indexOf('/', refreshedUrl.indexOf("://") + 3);
			return pathStart < 0 ? null : "https://" + MEDIA_HOST + refreshedUrl.substring(pathStart);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static boolean isDiscordGifAttachmentUrl(String url) {
		try {
			URI uri = URI.create(url);
			String host = uri.getHost();
			return "https".equalsIgnoreCase(uri.getScheme())
					&& uri.getUserInfo() == null
					&& uri.getPort() == -1
					&& (CDN_HOST.equalsIgnoreCase(host) || MEDIA_HOST.equalsIgnoreCase(host))
					&& uri.getPath() != null
					&& uri.getPath().toLowerCase(Locale.ROOT).startsWith("/attachments/")
					&& hasGifExtension(uri.getPath());
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	private static boolean hasGifExtension(String path) {
		return path.toLowerCase(Locale.ROOT).endsWith(".gif");
	}

	private static int trimTrailingPunctuation(String message, int end) {
		while (end > 0 && ".,;:!?)]}".indexOf(message.charAt(end - 1)) >= 0) {
			end--;
		}
		return end;
	}
}