package eu.hexasis.baseline.client;

public final class ChatImageData {
	private final int width;
	private final int height;
	private final java.util.List<Frame> frames;

	ChatImageData(int width, int height, byte[] pngBytes) {
		this(width, height, java.util.List.of(new Frame(pngBytes, 100)));
	}

	ChatImageData(int width, int height, java.util.List<Frame> frames) {
		this.width = width;
		this.height = height;
		this.frames = java.util.List.copyOf(frames);
	}

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	public byte[] pngBytes() {
		return framePngBytes(0);
	}

	public int frameCount() {
		return frames.size();
	}

	public byte[] framePngBytes(int index) {
		return frames.get(index).pngBytes().clone();
	}

	public int frameDurationMillis(int index) {
		return frames.get(index).durationMillis();
	}

	int encodedSize() {
		return frames.stream().mapToInt(frame -> frame.pngBytes().length).sum();
	}

	record Frame(byte[] pngBytes, int durationMillis) {
		Frame {
			pngBytes = pngBytes.clone();
			if (durationMillis < 1) {
				throw new IllegalArgumentException("Frame duration must be positive");
			}
		}
	}
}
