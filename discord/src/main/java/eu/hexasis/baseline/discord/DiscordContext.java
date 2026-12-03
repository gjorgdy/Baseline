package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.entities.Guild;

record DiscordContext(DiscordConfiguration configuration, DiscordAccountStore accounts,
		String globalChannel, Guild guild, DiscordWarnings warnings) {
}
