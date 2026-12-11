package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselinePrivateMessageRequest(UUID senderId, String recipientName, String message) {
}