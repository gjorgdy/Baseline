package eu.hexasis.baseline.client.chat;

public final class ChatImageData {
	private final int width;
	private final int height;
	private final java.util.List<Frame> frames;
	private final int sourceWidth;
	private final int sourceHeight;
	private final java.util.List<Frame> sourceFrames;

	ChatImageData(int width, int height, byte[] pngBytes) {
		this(width, height, java.util.List.of(new Frame(pngBytes, 100)));
	}

	ChatImageData(int width, int height, java.util.List<Frame> frames) {
		this(width, height, frames, width, height, frames);
	}

	ChatImageData(int width, int height, java.util.List<Frame> frames,
			int sourceWidth, int sourceHeight, java.util.List<Frame> sourceFrames) {
		this.width = width;
		this.height = height;
		this.frames = java.util.List.copyOf(frames);
		this.sourceWidth = sourceWidth;
		this.sourceHeight = sourceHeight;
		this.sourceFrames = java.util.List.copyOf(sourceFrames);
	}

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	public int sourceWidth() {
		return sourceWidth;
	}

	public int sourceHeight() {
		return sourceHeight;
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

	public byte[] sourceFramePngBytes(int index) {
		return sourceFrames.get(index).pngBytes().clone();
	}

	public int frameDurationMillis(int index) {
		return frames.get(index).durationMillis();
	}

	int encodedSize() {
		return frames.stream().mapToInt(frame -> frame.pngBytes().length).sum()
				+ sourceFrames.stream().mapToInt(frame -> frame.pngBytes().length).sum();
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
