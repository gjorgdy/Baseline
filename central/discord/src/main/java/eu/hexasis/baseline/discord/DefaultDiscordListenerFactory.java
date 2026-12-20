package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.JDA;

import java.util.function.Consumer;

final class DefaultDiscordListenerFactory implements DiscordListenerFactory {
	@Override
	public DiscordListenerComponents create(
			Context context, Consumer<String> inboundFrames, GameProfileResolver profileResolver, JDA jda) {
		return new DefaultDiscordListenerComponents(context, inboundFrames, profileResolver, jda);
	}
}