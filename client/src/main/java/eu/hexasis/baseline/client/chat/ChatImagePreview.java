package eu.hexasis.baseline.client.chat;

import java.net.URI;

public record ChatImagePreview(String url, ChatImageData image) {
	public String fileName() {
		String path;
		try {
			path = URI.create(url).getPath();
		} catch (IllegalArgumentException exception) {
			path = url;
		}
		if (path == null || path.isBlank()) {
			return "media";
		}
		int lastSlash = path.lastIndexOf('/');
		String fileName = path.substring(lastSlash + 1);
		return fileName.isBlank() ? "media" : fileName;
	}

	public int width() {
		return image.width();
	}

	public int height() {
		return image.height();
	}

	public int sourceWidth() {
		return image.sourceWidth();
	}

	public int sourceHeight() {
		return image.sourceHeight();
	}

	public byte[] pngBytes() {
		return image.pngBytes();
	}

	public int frameCount() {
		return image.frameCount();
	}

	public byte[] framePngBytes(int index) {
		return image.framePngBytes(index);
	}

	public byte[] sourceFramePngBytes(int index) {
		return image.sourceFramePngBytes(index);
	}

	public int frameDurationMillis(int index) {
		return image.frameDurationMillis(index);
	}

	public int currentFrameIndex(long timeMillis) {
		long totalDuration = 0;
		for (int index = 0; index < frameCount(); index++) {
			totalDuration += frameDurationMillis(index);
		}
		long frameTime = Math.floorMod(timeMillis, totalDuration);
		for (int index = 0; index < frameCount(); index++) {
			frameTime -= frameDurationMillis(index);
			if (frameTime < 0) {
				return index;
			}
		}
		return 0;
	}

	public boolean isVideo() {
		int end = url.length();
		int queryIndex = url.indexOf('?');
		if (queryIndex >= 0) {
			end = queryIndex;
		}
		int fragmentIndex = url.indexOf('#');
		if (fragmentIndex >= 0 && fragmentIndex < end) {
			end = fragmentIndex;
		}
		return url.substring(0, end).toLowerCase(java.util.Locale.ROOT).endsWith(".mp4");
	}
}
