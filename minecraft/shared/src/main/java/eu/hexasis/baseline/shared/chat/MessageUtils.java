package eu.hexasis.baseline.shared.chat;

import net.minecraft.network.chat.Component;

import java.util.Objects;

public final class MessageUtils {

	private static final int LIFECYCLE_TEXT_COLOR = 0xAAAAAA;
	private static final String JOINED_TRANSLATION_KEY = "multiplayer.player.joined";
	private static final String LEFT_TRANSLATION_KEY = "multiplayer.player.left";

	private MessageUtils() {}

	public static Component formatJoin(String playerName, int roleColor, int eventColor) {
		return prependPipe(Component.translatable(
				JOINED_TRANSLATION_KEY, Component.literal(playerName).withColor(roleColor))
					.withColor(LIFECYCLE_TEXT_COLOR),
				eventColor);
	}

	public static Component formatLeave(String playerName, int roleColor, int eventColor) {
		return prependPipe(Component.translatable(
				LEFT_TRANSLATION_KEY, Component.literal(playerName).withColor(roleColor))
					.withColor(LIFECYCLE_TEXT_COLOR),
				eventColor);
	}

	public static Component prependPipeToVanillaEvent(Component message, int eventColor) {
		Component greyMessage = Objects.requireNonNull(message, "message")
				.copy()
				.withColor(LIFECYCLE_TEXT_COLOR);
		return prependPipe(greyMessage, eventColor);
	}

	public static Component prependPipe(Component component, int color) {
		return Component.literal("| ").withColor(color).append(Objects.requireNonNull(component, "component"));
	}

}