package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineEvent;

import java.util.Objects;

public final class EventDisplayPolicy {
	private EventDisplayPolicy() {
	}

	public static boolean isLocallyPublishedJoin(BaselineEvent event, String localServerId) {
		Objects.requireNonNull(event);
		Objects.requireNonNull(localServerId);
		return event.title().equals("Player joined") && event.sourceServerId().equals(localServerId);
	}

	public static boolean shouldDisplayLive(BaselineEvent event, String localServerId) {
		Objects.requireNonNull(event);
		Objects.requireNonNull(localServerId);
		return !event.sourceServerId().equals(localServerId)
				&& AdvancementMessageType.fromEventTitle(event.title()).isPresent();
	}
}