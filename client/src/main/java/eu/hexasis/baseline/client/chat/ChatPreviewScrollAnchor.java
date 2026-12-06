package eu.hexasis.baseline.client.chat;

import java.util.List;
import java.util.Objects;

/** Keeps the first visible chat row anchored while preview rows are rebuilt. */
public record ChatPreviewScrollAnchor<T>(T message, int rowWithinMessage, int previousPosition) {
	public ChatPreviewScrollAnchor {
		Objects.requireNonNull(message, "message");
		if (rowWithinMessage < 0 || previousPosition < 0) {
			throw new IllegalArgumentException("Chat preview scroll positions must not be negative.");
		}
	}

	public static <T> ChatPreviewScrollAnchor<T> capture(List<T> lineMessages, int scrollPosition) {
		if (lineMessages.isEmpty()) {
			return null;
		}
		int position = Math.max(0, Math.min(scrollPosition, lineMessages.size() - 1));
		T message = lineMessages.get(position);
		if (message == null) {
			return null;
		}
		int rowWithinMessage = 0;
		for (int index = 0; index < position; index++) {
			if (Objects.equals(lineMessages.get(index), message)) {
				rowWithinMessage++;
			}
		}
		return new ChatPreviewScrollAnchor<>(message, rowWithinMessage, position);
	}

	public int findPosition(List<T> lineMessages, int maximumPosition) {
		int occurrence = 0;
		int lastMatchingPosition = -1;
		for (int index = 0; index < lineMessages.size(); index++) {
			if (!Objects.equals(lineMessages.get(index), message)) {
				continue;
			}
			lastMatchingPosition = index;
			if (occurrence++ == rowWithinMessage) {
				return clamp(index, maximumPosition);
			}
		}
		return clamp(lastMatchingPosition >= 0 ? lastMatchingPosition : previousPosition, maximumPosition);
	}

	private static int clamp(int position, int maximumPosition) {
		return Math.max(0, Math.min(position, maximumPosition));
	}
}