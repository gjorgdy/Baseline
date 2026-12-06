package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.entities.Guild;

import java.util.Map;

record Context(Configuration configuration, AccountStore accounts,
		String globalChannel, Map<String, String> serverScopes, Guild guild, Warnings warnings) {
}
