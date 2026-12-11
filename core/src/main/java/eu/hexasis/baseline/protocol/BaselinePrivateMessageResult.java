package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselinePrivateMessageResult(
		UUID senderId,
		UUID recipientId,
		String recipientName,
		String privateMessage,
		String sourceServerName,
		String status,
		String message) {
	public BaselinePrivateMessageResult(UUID senderId, String recipientName, String status, String message) {
		this(senderId, null, recipientName, null, null, status, message);
	}
}