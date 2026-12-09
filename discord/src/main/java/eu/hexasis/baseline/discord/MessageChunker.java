package eu.hexasis.baseline.discord;

import java.util.ArrayList;
import java.util.List;

final class MessageChunker {
	private MessageChunker() {
	}

	static List<String> split(String message, int maxLength) {
		if (message == null) {
			throw new IllegalArgumentException("Message must not be null");
		}
		if (maxLength < 2) {
			throw new IllegalArgumentException("Maximum message length must be at least two characters");
		}
		if (message.isEmpty()) {
			return List.of("");
		}
		List<String> chunks = new ArrayList<>();
		int start = 0;
		while (start < message.length()) {
			int end = Math.min(start + maxLength, message.length());
			if (end < message.length() && Character.isHighSurrogate(message.charAt(end - 1))
					&& Character.isLowSurrogate(message.charAt(end))) {
				end--;
			}
			if (end < message.length()) {
				int whitespaceBoundary = lastWhitespaceBoundary(message, start, end);
				if (whitespaceBoundary > start) {
					end = whitespaceBoundary;
				}
			}
			chunks.add(message.substring(start, end));
			start = end;
		}
		return List.copyOf(chunks);
	}

	private static int lastWhitespaceBoundary(String message, int start, int end) {
		int boundary = -1;
		for (int index = start; index < end;) {
			int codePoint = message.codePointAt(index);
			index += Character.charCount(codePoint);
			if (Character.isWhitespace(codePoint)) {
				boundary = index;
			}
		}
		return boundary;
	}
}