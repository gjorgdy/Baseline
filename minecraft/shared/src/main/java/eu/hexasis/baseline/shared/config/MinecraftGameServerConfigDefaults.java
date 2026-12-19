package eu.hexasis.baseline.shared.config;

import eu.hexasis.baseline.client.config.LanguageConfig;
import eu.hexasis.baseline.server.config.GameServerConfigDefaults;

/** Registers the event and language options supported by Minecraft integrations. */
public final class MinecraftGameServerConfigDefaults {
	private MinecraftGameServerConfigDefaults() {
	}

	public static GameServerConfigDefaults create() {
		return new GameServerConfigDefaults()
				.registerEvent("join_color", "#55FF55")
				.registerEvent("leave_color", "#FF5555")
				.registerEvent("death_color", "#AA0000")
				.registerEvent("advancement_color", "#AA55FF")
				.registerLanguageMessages(LanguageConfig.defaultMessages());
	}
}