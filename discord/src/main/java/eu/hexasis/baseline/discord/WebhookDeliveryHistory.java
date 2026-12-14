package eu.hexasis.baseline.discord;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Keeps a bounded, in-memory history of webhook delivery attempts without storing message content. */
public final class WebhookDeliveryHistory {
	private static final int MAX_DELIVERIES = 200;
	private static final int MAX_ATTEMPT_HISTORY = 8;
	private final AtomicLong nextId = new AtomicLong();
	private final Map<Long, WebhookDeliverySnapshot> deliveries = new LinkedHashMap<>();

	public synchronized long begin(String operation, String channel) {
		long now = System.currentTimeMillis();
		long id = nextId.incrementAndGet();
		deliveries.put(id, new WebhookDeliverySnapshot(id, now, operation, channel,
				"pending", 1, List.of(attemptEntry(now, "Attempt 1 queued")), now, null));
		trimHistory();
		return id;
	}

	public synchronized void retrying(long id, int nextAttempt, String diagnostic) {
		update(id, "retrying", nextAttempt, "Attempt " + (nextAttempt - 1)
				+ " failed temporarily; attempt " + nextAttempt + " scheduled", diagnostic);
	}

	public synchronized void delivered(long id, int attempt) {
		update(id, "delivered", attempt, "Attempt " + attempt + " delivered", null);
	}

	public synchronized void rejected(long id, int attempt, String diagnostic) {
		update(id, "rejected", attempt, "Attempt " + attempt + " permanently rejected", diagnostic);
	}

	public synchronized void failed(long id, int attempt, String diagnostic) {
		update(id, "failed", attempt, "Attempt " + attempt + " failed", diagnostic);
	}

	public synchronized void cancelled(long id, String diagnostic) {
		WebhookDeliverySnapshot delivery = deliveries.get(id);
		if (delivery != null && isPending(delivery.status())) {
			update(id, "cancelled", delivery.attemptCount(), "Delivery cancelled during shutdown", diagnostic);
		}
	}

	public synchronized List<WebhookDeliverySnapshot> recent() {
		List<WebhookDeliverySnapshot> recent = new ArrayList<>(deliveries.values());
		java.util.Collections.reverse(recent);
		return List.copyOf(recent);
	}

	private void update(long id, String status, int attempts, String note, String diagnostic) {
		WebhookDeliverySnapshot current = deliveries.get(id);
		if (current == null) {
			return;
		}
		List<String> attemptHistory = new ArrayList<>(current.attemptHistory());
		attemptHistory.add(attemptEntry(System.currentTimeMillis(), note));
		if (attemptHistory.size() > MAX_ATTEMPT_HISTORY) {
			attemptHistory.removeFirst();
		}
		deliveries.put(id, new WebhookDeliverySnapshot(current.id(), current.submittedAtMillis(),
				current.operation(), current.channel(), status, attempts, attemptHistory,
					System.currentTimeMillis(), diagnostic));
		trimHistory();
	}

	private static String attemptEntry(long timestamp, String description) {
		return Instant.ofEpochMilli(timestamp) + " · " + description;
	}

	private static boolean isPending(String status) {
		return status.equals("pending") || status.equals("retrying");
	}

	private void trimHistory() {
		while (deliveries.size() > MAX_DELIVERIES) {
			deliveries.remove(deliveries.keySet().iterator().next());
		}
	}
}