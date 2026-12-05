package eu.hexasis.baseline.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class ScreenshotShareState {
	private static final int MAX_SHAREABLE_SCREENSHOTS = 32;
	private static final Map<String, Path> SHAREABLE_SCREENSHOTS = new LinkedHashMap<>();
	private static volatile Path latestScreenshot;

	private ScreenshotShareState() {
	}

	public static void setLatestScreenshot(Path screenshot) {
		latestScreenshot = screenshot;
	}

	public static Path latestScreenshot() {
		Path screenshot = latestScreenshot;
		return screenshot != null && Files.isRegularFile(screenshot) ? screenshot : null;
	}

	public static synchronized String registerShareableScreenshot(Path screenshot) {
		if (screenshot == null || !Files.isRegularFile(screenshot)) {
			return null;
		}
		String token = UUID.randomUUID().toString();
		SHAREABLE_SCREENSHOTS.put(token, screenshot);
		while (SHAREABLE_SCREENSHOTS.size() > MAX_SHAREABLE_SCREENSHOTS) {
			String oldestToken = SHAREABLE_SCREENSHOTS.keySet().iterator().next();
			SHAREABLE_SCREENSHOTS.remove(oldestToken);
		}
		return token;
	}

	public static synchronized Path screenshotForShareToken(String token) {
		Path screenshot = SHAREABLE_SCREENSHOTS.get(token);
		if (screenshot == null || !Files.isRegularFile(screenshot)) {
			SHAREABLE_SCREENSHOTS.remove(token);
			return null;
		}
		return screenshot;
	}

	public static synchronized String screenshotTokenForMessage(String message) {
		if (message == null || message.isEmpty()) {
			return null;
		}
		SHAREABLE_SCREENSHOTS.entrySet().removeIf(entry -> !Files.isRegularFile(entry.getValue()));
		String matchedToken = null;
		for (Map.Entry<String, Path> entry : SHAREABLE_SCREENSHOTS.entrySet()) {
			if (message.contains(entry.getValue().getFileName().toString())) {
				matchedToken = entry.getKey();
			}
		}
		return matchedToken;
	}
}