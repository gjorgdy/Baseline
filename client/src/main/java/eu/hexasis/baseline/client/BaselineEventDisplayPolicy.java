package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineEvent;

import java.util.Objects;

public final class BaselineEventDisplayPolicy {
	private BaselineEventDisplayPolicy() {
	}

	public static boolean isLocallyPublishedJoin(BaselineEvent event, String localServerId) {
		Objects.requireNonNull(event);
		Objects.requireNonNull(localServerId);
		return event.title().equals("Player joined") && event.sourceServerId().equals(localServerId);
	}

	public static boolean shouldDisplayLive(BaselineEvent event, String localServerId) {
		Objects.requireNonNull(event);
		Objects.requireNonNull(localServerId);
		if (event.title().equals("Player died")) {
			return false;
		}
		boolean locallyHandledLifecycleEvent = event.sourceServerId().equals(localServerId)
				&& (event.title().equals("Player joined") || event.title().equals("Player left"));
		return !locallyHandledLifecycleEvent;
	}
}