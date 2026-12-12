package eu.hexasis.baseline.minecraft.chat;

import eu.hexasis.baseline.client.chat.PrivateMessageNameColor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;

public final class PlayerLifecycleMessage {
	private static final int DEFAULT_ROLE_COLOR = 0xFFFFFF;
	private static final String JOINED_TRANSLATION_KEY = "multiplayer.player.joined";
	private static final String LEFT_TRANSLATION_KEY = "multiplayer.player.left";

	private PlayerLifecycleMessage() {
	}

	public static Component formatJoin(String playerName, int roleColor) {
		return format(playerName, " joined the game", roleColor);
	}

	public static Component formatLeave(String playerName, int roleColor) {
		return format(playerName, " left the game", roleColor);
	}

	public static Component formatVanillaMessage(Component message) {
		if (!(message.getContents() instanceof TranslatableContents contents)) {
			return message;
		}
		String suffix = switch (contents.getKey()) {
			case JOINED_TRANSLATION_KEY -> " joined the game";
			case LEFT_TRANSLATION_KEY -> " left the game";
			default -> null;
		};
		Object[] arguments = contents.getArgs();
		if (suffix == null || arguments.length == 0) {
			return message;
		}
		Component playerName = arguments[0] instanceof Component component
				? component : Component.literal(String.valueOf(arguments[0]));
		TextColor color = playerName.getStyle().getColor();
		int roleColor = color == null ? DEFAULT_ROLE_COLOR : color.getValue();
		return format(playerName, suffix, roleColor);
	}

	private static Component format(String playerName, String suffix, int roleColor) {
		return format(Component.literal(playerName), suffix, roleColor);
	}

	private static Component format(Component playerName, String suffix, int roleColor) {
		MutableComponent formattedName = playerName.copy().withStyle(style -> style.withColor(
				PrivateMessageNameColor.limitSaturationAndLightness(roleColor)));
		return formattedName.append(Component.literal(suffix).withStyle(ChatFormatting.GRAY));
	}
}