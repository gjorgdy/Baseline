package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.util.EnumSet;

final class DiscordWarnings {
	private final DiscordConfiguration configuration;
	private Guild guild;

	DiscordWarnings(DiscordConfiguration configuration) {
		this.configuration = configuration;
	}

	void setGuild(Guild guild) {
		this.guild = guild;
	}

	void warn(String message) {
		System.err.println("Discord warning: " + message);
	}

	void checkChannel(TextChannel channel) {
		var self = guild.getSelfMember();
		if (!self.hasPermission(channel, Permission.VIEW_CHANNEL)) {
			warn("Bot lacks View Channel in #" + channel.getName()
					+ "; messages cannot be read or delivered there.");
		}
		if (!self.hasPermission(channel, Permission.MANAGE_WEBHOOKS)) {
			warn("Bot lacks Manage Webhooks in #" + channel.getName()
					+ "; the channel webhook cannot be created or reconfigured.");
		}
	}

	void checkLogChannel(TextChannel channel) {
		var self = guild.getSelfMember();
		if (!self.hasPermission(channel, Permission.VIEW_CHANNEL)) {
			warn("Bot lacks View Channel in the configured Discord log channel.");
		}
		if (!self.hasPermission(channel, Permission.MESSAGE_SEND)) {
			warn("Bot lacks Send Messages in the configured Discord log channel.");
		}
	}

	void checkRole(Role role) {
		if (!guild.getSelfMember().hasPermission(Permission.MANAGE_ROLES)) {
			warn("Bot lacks Manage Roles for Discord role " + role.getName() + ".");
		} else if (!guild.getSelfMember().canInteract(role)) {
			warn("Bot cannot manage Discord role " + role.getName()
					+ "; move the bot's highest role above the mapped role.");
		}
	}

	void warnDiscordFailure(String operation, Throwable failure) {
		String message = "Discord could not " + operation + ": " + failure.getMessage()
				+ ". Check the bot's guild/channel permissions and role hierarchy.";
		warn(message);
		if (guild == null || configuration.logChannelId() == null) {
			return;
		}
		TextChannel logChannel = guild.getTextChannelById(configuration.logChannelId());
		if (logChannel == null || !guild.getSelfMember().hasPermission(
				logChannel, Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND)) {
			return;
		}
		logChannel.sendMessage(message)
				.setAllowedMentions(EnumSet.noneOf(net.dv8tion.jda.api.entities.Message.MentionType.class))
				.queue(ignored -> { }, logFailure ->
						warn("Could not post a Discord sync warning to the configured log channel: "
								+ logFailure.getMessage()));
	}
}
