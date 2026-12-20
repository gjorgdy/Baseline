package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.JDA;

import java.util.function.Consumer;

/** Creates the listener group owned by a Discord integration. */
public interface DiscordListenerFactory {
	/**
	 * Creates listeners using the supplied integration services.
	 *
	 * @param context shared Discord settings, account access, guild, warnings, and task executor
	 * @param inboundFrames consumer for relay frames received from Discord chat
	 * @param profileResolver game-platform username and UUID resolver
	 * @param jda active Discord session
	 * @return the listener group and its synchronization operations
	 */
	DiscordListenerComponents create(
			Context context, Consumer<String> inboundFrames, GameProfileResolver profileResolver, JDA jda);

	/** Returns the standard listener factory used by the Central composition root. */
	static DiscordListenerFactory standard() {
		return new DefaultDiscordListenerFactory();
	}
}