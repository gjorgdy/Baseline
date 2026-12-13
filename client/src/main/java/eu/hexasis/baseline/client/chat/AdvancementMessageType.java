package eu.hexasis.baseline.client.chat;

import java.util.Objects;
import java.util.Optional;

public enum AdvancementMessageType {
	TASK("Advancement earned", "chat.type.advancement.task"),
	GOAL("Goal reached", "chat.type.advancement.goal"),
	CHALLENGE("Challenge completed", "chat.type.advancement.challenge");

	private final String eventTitle;
	private final String translationKey;

	AdvancementMessageType(String eventTitle, String translationKey) {
		this.eventTitle = eventTitle;
		this.translationKey = translationKey;
	}

	public String eventTitle() {
		return eventTitle;
	}

	public String translationKey() {
		return translationKey;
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