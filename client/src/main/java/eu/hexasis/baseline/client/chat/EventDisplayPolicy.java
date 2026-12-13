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

	public static boolean hasColoredPipePrefix(String message, boolean hasColor) {
		return hasColor && message != null && message.startsWith("| ");
	}

	public static int slightlyDarkenBackground(int color) {
		int alpha = color >>> 24;
		int darkerAlpha = Math.min(0xFF, alpha + (alpha + 3) / 4);
		int red = (color >>> 16 & 0xFF) * 9 / 10;
		int green = (color >>> 8 & 0xFF) * 9 / 10;
		int blue = (color & 0xFF) * 9 / 10;
		return (darkerAlpha << 24) | (red << 16) | (green << 8) | blue;
	}
}