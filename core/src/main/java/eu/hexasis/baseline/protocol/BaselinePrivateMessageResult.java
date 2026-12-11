package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselinePrivateMessageResult(
		UUID senderId,
		String recipientName,
		String status,
		String message) {
}