package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.entities.Guild;

record Context(Configuration configuration, AccountStore accounts,
		String globalChannel, Guild guild, Warnings warnings, EventTaskExecutor eventTasks) {
}
