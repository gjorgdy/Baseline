package eu.hexasis.baseline.client;

public record ChatImagePreview(String url, ChatImageData image) {
	public int width() {
		return image.width();
	}

	public int height() {
		return image.height();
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
}
