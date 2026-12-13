package eu.hexasis.baseline.minecraft.chat;

import net.minecraft.network.chat.Component;

public final class PlayerLifecycleMessage {

	private static final String JOINED_TRANSLATION_KEY = "multiplayer.player.joined";
	private static final String LEFT_TRANSLATION_KEY = "multiplayer.player.left";
	private static final String JOINED_SUFFIX = " joined the game";
	private static final String LEFT_SUFFIX = " left the game";

	private PlayerLifecycleMessage() {}

	public static Component formatJoin(String playerName, int roleColor) {
		return Component.literal("| ").withColor(0x00FF00).append(
				Component.translatable(JOINED_TRANSLATION_KEY, Component.literal(playerName).withColor(roleColor))
				.withColor(0xAAAAAA));
	}

	public static Component formatLeave(String playerName, int roleColor) {
		return Component.literal("| ").withColor(0xFFFF00).append(
				Component.translatable(LEFT_TRANSLATION_KEY, Component.literal(playerName).withColor(roleColor))
				.withColor(0xAAAAAA));
	}

}