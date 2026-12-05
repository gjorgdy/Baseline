package eu.hexasis.baseline.client.image;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class ScreenshotShareState {
	private static final int MAX_SHAREABLE_SCREENSHOTS = 32;
	private static final Map<String, Path> SHAREABLE_SCREENSHOTS = new LinkedHashMap<>();
	private static final Map<String, Path> TEMPORARY_PREVIEWS = new LinkedHashMap<>();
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
			removeShareableScreenshot(oldestToken);
		}
		return token;
	}

	static synchronized void registerShareableClipboardImage(UUID imageId, byte[] imageBytes) throws IOException {
		if (imageBytes == null || imageBytes.length == 0) {
			return;
		}
		String fileName = clipboardImageFileName(imageId);
		Path directory = Files.createTempDirectory("baseline-chat-image-");
		Path preview = directory.resolve(fileName);
		try {
			Files.write(preview, imageBytes);
			String token = registerShareableScreenshot(preview);
			if (token == null) {
				deleteTemporaryPreview(preview);
				return;
			}
			TEMPORARY_PREVIEWS.put(token, preview);
		} catch (IOException exception) {
			deleteTemporaryPreview(preview);
			throw exception;
		}
	}

	static String clipboardImageFileName(UUID imageId) {
		return "clipboard-" + imageId + ".png";
	}

	public static synchronized Path screenshotForShareToken(String token) {
		Path screenshot = SHAREABLE_SCREENSHOTS.get(token);
		if (screenshot == null || !Files.isRegularFile(screenshot)) {
			removeShareableScreenshot(token);
			return null;
		}
		return screenshot;
	}

	public static synchronized String screenshotTokenForMessage(String message) {
		if (message == null || message.isEmpty()) {
			return null;
		}
		for (String token : SHAREABLE_SCREENSHOTS.keySet().toArray(String[]::new)) {
			if (!Files.isRegularFile(SHAREABLE_SCREENSHOTS.get(token))) {
				removeShareableScreenshot(token);
			}
		}
		String matchedToken = null;
		for (Map.Entry<String, Path> entry : SHAREABLE_SCREENSHOTS.entrySet()) {
			if (message.contains(entry.getValue().getFileName().toString())) {
				matchedToken = entry.getKey();
			}
		}
		return matchedToken;
	}

	private static void removeShareableScreenshot(String token) {
		SHAREABLE_SCREENSHOTS.remove(token);
		Path temporaryPreview = TEMPORARY_PREVIEWS.remove(token);
		if (temporaryPreview != null) {
			deleteTemporaryPreview(temporaryPreview);
		}
	}

	private static void deleteTemporaryPreview(Path preview) {
		try {
			Files.deleteIfExists(preview);
			Path directory = preview.getParent();
			if (directory != null) {
				Files.deleteIfExists(directory);
			}
		} catch (IOException exception) {
			System.getLogger(ScreenshotShareState.class.getName()).log(
					System.Logger.Level.WARNING, "Could not remove a temporary chat image preview.", exception);
		}
	}
}