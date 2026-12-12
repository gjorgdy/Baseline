package eu.hexasis.baseline.client.chat;

import java.util.Objects;
import java.util.Optional;

public enum AdvancementMessageType {
	TASK("Advancement earned", "chat.type.advancement.task", 0x55FF55),
	GOAL("Goal reached", "chat.type.advancement.goal", 0x55FF55),
	CHALLENGE("Challenge completed", "chat.type.advancement.challenge", 0xAA00AA);

	private final String eventTitle;
	private final String translationKey;
	private final int chatColor;

	AdvancementMessageType(String eventTitle, String translationKey, int chatColor) {
		this.eventTitle = eventTitle;
		this.translationKey = translationKey;
		this.chatColor = chatColor;
	}

	public String eventTitle() {
		return eventTitle;
	}

	public String translationKey() {
		return translationKey;
	}

	public int chatColor() {
		return chatColor;
	}

	public static AdvancementMessageType fromFrameName(String frameName) {
		return switch (Objects.requireNonNull(frameName)) {
			case "TASK" -> TASK;
			case "GOAL" -> GOAL;
			case "CHALLENGE" -> CHALLENGE;
			default -> throw new IllegalArgumentException("Unknown advancement frame: " + frameName);
		};
	}

	public static Optional<AdvancementMessageType> fromEventTitle(String eventTitle) {
		return switch (Objects.requireNonNull(eventTitle)) {
			case "Advancement earned" -> Optional.of(TASK);
			case "Goal reached" -> Optional.of(GOAL);
			case "Challenge completed" -> Optional.of(CHALLENGE);
			default -> Optional.empty();
		};
	}
}