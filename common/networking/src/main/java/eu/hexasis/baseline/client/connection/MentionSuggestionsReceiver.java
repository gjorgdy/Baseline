package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;

import java.util.Objects;
import java.util.function.Consumer;

/** Dispatches validated mention suggestions received from a compatible Minecraft server. */
public final class MentionSuggestionsReceiver {
	private static volatile Consumer<BaselineMentionSuggestions> handler = ignored -> { };

	private MentionSuggestionsReceiver() {
	}

	/** Installs the active chat UI's handler for incoming suggestion results. */
	public static void setHandler(Consumer<BaselineMentionSuggestions> handler) {
		MentionSuggestionsReceiver.handler = Objects.requireNonNull(handler);
	}

	/** Delivers a validated suggestion result to the currently active handler. */
	public static void receive(BaselineMentionSuggestions suggestions) {
		handler.accept(Objects.requireNonNull(suggestions));
	}
}