package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselinePrivateMessage(
		UUID senderId,
		String senderName,
		UUID recipientId,
		String recipientName,
		String message) {
}