package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.List;
import java.util.regex.Pattern;

public final class Warnings {
	private static final int MAX_DIAGNOSTICS = 100;
	private static final Pattern CREDENTIAL_PATTERN = Pattern.compile(
			"(?i)(token|secret|password)(\\s*[:=]\\s*)[^\\s,;]+|https?://discord(?:app)?\\.com/api/webhooks/\\d+/[^\\s]+");
	private final Configuration configuration;
	private final ArrayDeque<DiscordDiagnostic> diagnostics = new ArrayDeque<>();
	private Guild guild;

	public Warnings(Configuration configuration) {
		this.configuration = configuration;
	}

	public void setGuild(Guild guild) {
		this.guild = guild;
	}

	public void warn(String message) {
		String redactedMessage = redact(message);
		System.err.println("Discord warning: " + redactedMessage);
		synchronized (diagnostics) {
			diagnostics.addLast(new DiscordDiagnostic(System.currentTimeMillis(), redactedMessage));
			while (diagnostics.size() > MAX_DIAGNOSTICS) diagnostics.removeFirst();
		}
	}

	public List<DiscordDiagnostic> recentDiagnostics() {
		synchronized (diagnostics) {
			return List.copyOf(diagnostics);
		}
	}

	public void checkChannel(TextChannel channel) {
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

	public void checkLogChannel(TextChannel channel) {
		var self = guild.getSelfMember();
		if (!self.hasPermission(channel, Permission.VIEW_CHANNEL)) {
			warn("Bot lacks View Channel in the configured Discord log channel.");
		}
		if (!self.hasPermission(channel, Permission.MESSAGE_SEND)) {
			warn("Bot lacks Send Messages in the configured Discord log channel.");
		}
	}

	public void checkRole(Role role) {
		if (!guild.getSelfMember().hasPermission(Permission.MANAGE_ROLES)) {
			warn("Bot lacks Manage Roles for Discord role " + role.getName() + ".");
		} else if (!guild.getSelfMember().canInteract(role)) {
			warn("Bot cannot manage Discord role " + role.getName()
					+ "; move the bot's highest role above the mapped role.");
		}
	}

	public void warnDiscordFailure(String operation, Throwable failure) {
		String failureType = failure instanceof ErrorResponseException responseException
				? responseException.getErrorResponse().name() : failure.getClass().getSimpleName();
		String message = "Discord could not " + operation + " (" + failureType
				+ "). Check the bot's guild/channel permissions and role hierarchy.";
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
							+ logFailure.getClass().getSimpleName()));
	}

	private static String redact(String message) {
		return CREDENTIAL_PATTERN.matcher(message).replaceAll(match -> {
			String credentialName = match.group(1);
			return credentialName == null ? "[Discord webhook URL redacted]"
					: credentialName + match.group(2) + "[redacted]";
		});
	}
}
