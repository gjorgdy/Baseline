package eu.hexasis.baseline.discord;

import java.util.List;

/** Redacted runtime status and attempt history for a Discord webhook delivery. */
public record WebhookDeliverySnapshot(
		long id,
		long submittedAtMillis,
		String operation,
		String channel,
		String status,
		int attemptCount,
		List<String> attemptHistory,
		long updatedAtMillis,
		String diagnostic) {
	public WebhookDeliverySnapshot {
		attemptHistory = List.copyOf(attemptHistory);
	}
}