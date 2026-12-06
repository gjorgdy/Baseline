package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import net.dv8tion.jda.api.entities.Webhook;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.sql.SQLException;
import java.util.UUID;

final class AdminCommands extends ListenerAdapter {
	private final Context context;
	private final AccountSynchronizer synchronizer;

	AdminCommands(Context context, AccountSynchronizer synchronizer) {
		this.context = context;
		this.synchronizer = synchronizer;
	}

	void register() {
		SubcommandData channelLink = new SubcommandData("channel-link", "Map a Baseline chat channel to Discord")
				.addOptions(
						new OptionData(OptionType.STRING, "baseline-channel",
								"Baseline channel, e.g. baseline/general or vanilla/general", true),
						new OptionData(OptionType.CHANNEL, "discord-channel",
								"Discord text channel", true).setChannelTypes(ChannelType.TEXT));
		SubcommandData roleLink = new SubcommandData("role-link", "Map a Baseline role to a Discord role")
				.addOptions(
						new OptionData(OptionType.STRING, "baseline-role",
								"Role, e.g. survival/moderator or */member for a global role", true),
						new OptionData(OptionType.ROLE, "discord-role", "Discord role", true));
		SubcommandData accountLink = new SubcommandData("account-link",
				"Link a Discord user and Minecraft UUID; creates the Baseline account if needed")
				.addOptions(
						new OptionData(OptionType.USER, "discord-user", "Discord user", true),
						new OptionData(OptionType.STRING, "minecraft-uuid", "Minecraft player UUID", true));
		SubcommandData channelUnlink = new SubcommandData("channel-unlink", "Remove a Baseline-to-Discord channel link")
				.addOption(OptionType.STRING, "baseline-channel", "Baseline channel identifier", true);
		SubcommandData roleUnlink = new SubcommandData("role-unlink", "Remove a Baseline-to-Discord role link")
				.addOption(OptionType.STRING, "baseline-role", "Baseline role, e.g. survival/moderator or */member", true);
		SubcommandData accountUnlink = new SubcommandData("account-unlink", "Unlink a Discord user from Baseline")
				.addOption(OptionType.USER, "discord-user", "Discord user", true);
		SubcommandData roleParent = new SubcommandData("role-parent", "Make a Baseline role inherit another role")
				.addOptions(
						new OptionData(OptionType.STRING, "child-role", "Child role, e.g. survival/helper", true),
						new OptionData(OptionType.STRING, "parent-role", "Parent role, e.g. survival/member", true));
		SubcommandData roleParentUnlink = new SubcommandData(
				"role-parent-unlink", "Remove a Baseline role's parent relation")
				.addOption(OptionType.STRING, "child-role", "Child role, e.g. survival/helper", true);
		context.guild().updateCommands()
				.addCommands(Commands.slash("baseline", "Administer Baseline Discord integration")
						.addSubcommands(channelLink, roleLink, accountLink, channelUnlink,
								roleUnlink, accountUnlink, roleParent, roleParentUnlink))
				.queue(ignored -> { },
						failure -> context.warnings().warnDiscordFailure("register slash commands", failure));
	}

	@Override
	public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
		if (!event.getName().equals("baseline")) {
			return;
		}
		if (!event.isFromGuild() || !event.getGuild().getId().equals(context.configuration().guildId())) {
			reply(event, "This command is only available in the configured Baseline guild.");
			return;
		}
		if (!context.configuration().adminUserIds().contains(event.getUser().getId())) {
			reply(event, "You are not authorized to administer Baseline's Discord integration.");
			return;
		}
		try {
			switch (event.getSubcommandName()) {
				case "channel-link" -> linkChannel(event);
				case "role-link" -> linkRole(event);
				case "account-link" -> linkAccount(event);
				case "channel-unlink" -> unlinkChannel(event);
				case "role-unlink" -> unlinkRole(event);
				case "account-unlink" -> unlinkAccount(event);
				case "role-parent" -> linkParentRole(event);
				case "role-parent-unlink" -> unlinkParentRole(event);
				default -> reply(event, "Unknown Baseline command.");
			}
		} catch (SQLException | IllegalArgumentException e) {
			reply(event, "Command failed: " + e.getMessage());
		}
	}

	private void linkChannel(SlashCommandInteractionEvent event) throws SQLException {
		String baselineChannel = event.getOption("baseline-channel").getAsString();
		validateBaselineChannel(baselineChannel);
		TextChannel target = event.getOption("discord-channel").getAsChannel().asTextChannel();
		context.warnings().checkChannel(target);
		String webhookName;
		if (baselineChannel.equals(context.globalChannel())) {
			webhookName = "Baseline";
		} else {
			String scope = baselineChannel.substring(0, baselineChannel.indexOf('/'));
			if (context.serverScopes().containsValue(scope)) {
				webhookName = Character.toUpperCase(scope.charAt(0)) + scope.substring(1);
			} else {
				webhookName = context.accounts().serverDisplayName(scope);
			}
		}
		if (webhookName.length() > 100) {
			webhookName = webhookName.substring(0, 100);
		}
		String configuredWebhookName = webhookName;
		event.deferReply(true).queue();
		target.createWebhook(configuredWebhookName).queue(
				webhook -> persistChannelWebhook(event, baselineChannel, target, webhook),
				failure -> {
					context.warnings().warnDiscordFailure(
							"create webhook in #" + target.getName(), failure);
					event.getHook().editOriginal("Could not create a webhook in " + target.getAsMention()
							+ ". Grant the bot **Manage Webhooks** for this channel and try again.").queue();
				});
	}

	private void persistChannelWebhook(
			SlashCommandInteractionEvent event, String baselineChannel, TextChannel channel, Webhook webhook) {
		String token = webhook.getToken();
		if (token == null || token.isBlank()) {
			context.warnings().warn("Discord created webhook " + webhook.getId()
					+ " without returning its token; the channel mapping was not saved.");
			webhook.delete().queue();
			event.getHook().editOriginal("Discord did not return a usable webhook token; the mapping was not saved.")
					.queue();
			return;
		}
		try {
			boolean replaced = context.accounts().linkDiscordChannel(
					baselineChannel, channel.getId(), webhook.getId(), token);
			System.out.printf("Discord admin %s linked %s to #%s using webhook %s%n",
					event.getUser().getId(), baselineChannel, channel.getName(), webhook.getId());
			String message = replaced ? "Replaced the existing Discord channel mapping for Baseline `"
					+ baselineChannel + "` with " : "Linked Baseline `" + baselineChannel + "` to ";
			event.getHook().editOriginal(message + channel.getAsMention() + " with a dedicated webhook.").queue();
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not save Discord webhook mapping for "
					+ baselineChannel + ": " + e.getMessage());
			webhook.delete().queue(
					ignored -> { },
					failure -> context.warnings().warnDiscordFailure(
							"remove an unlinked webhook from #" + channel.getName(), failure));
			event.getHook().editOriginal("Could not save the webhook mapping: " + e.getMessage()).queue();
		}
	}

	private void linkRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference baselineRole = BaselineRoleReference.parse(
				event.getOption("baseline-role").getAsString());
		Role target = event.getOption("discord-role").getAsRole();
		java.awt.Color discordColor = target.getColor();
		String roleColor = discordColor == null ? null
				: String.format(java.util.Locale.ROOT, "#%06X", discordColor.getRGB() & 0xFFFFFF);
		boolean created = context.accounts().ensureRole(
				baselineRole.serverId(), baselineRole.roleId(), target.getName(), roleColor);
		boolean replaced = context.accounts().linkDiscordRole(
				baselineRole.serverId(), baselineRole.roleId(), target.getId());
		synchronizer.synchronizeMappedRole(target.getId());
		context.warnings().checkRole(target);
		String roleReference = BaselineRoleReference.format(baselineRole.serverId(), baselineRole.roleId());
		System.out.printf("Discord admin %s linked Baseline role %s to %s (%s)%n",
				event.getUser().getId(), roleReference, target.getName(), target.getId());
		String reply = created
				? "Created Baseline role `" + roleReference
						+ "` from **" + target.getName() + "** and linked it."
				: (replaced ? "Replaced the existing Discord role mapping for Baseline role `"
						: "Linked Baseline role `") + roleReference
						+ "` to **" + target.getName() + "**.";
		reply(event, reply);
	}

	private void linkAccount(SlashCommandInteractionEvent event) throws SQLException {
		var discordUser = event.getOption("discord-user").getAsUser();
		if (discordUser.isBot()) {
			throw new IllegalArgumentException("A Discord bot user cannot be linked to a player account");
		}
		String uuidText = event.getOption("minecraft-uuid").getAsString();
		UUID minecraftId;
		try {
			minecraftId = UUID.fromString(uuidText);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Minecraft UUID must be a canonical UUID", e);
		}
		if (!minecraftId.toString().equalsIgnoreCase(uuidText)) {
			throw new IllegalArgumentException("Minecraft UUID must be a canonical UUID");
		}
		synchronizer.beginSynchronizationBatch();
		AccountStore.LinkResult result;
		try {
			result = context.accounts().linkDiscordToMinecraft(discordUser.getId(), minecraftId);
		} catch (SQLException | RuntimeException e) {
			synchronizer.endSynchronizationBatch();
			throw e;
		}
		synchronizer.synchronizeLinkedAccount(discordUser.getId());
		UUID accountId = result.accountId();
		System.out.printf("Discord admin %s linked Discord user %s to Minecraft %s (Baseline %s)%n",
				event.getUser().getId(), discordUser.getId(), minecraftId, accountId);
		if (result.replacedAccountId() != null) {
			reply(event, "Replaced the existing Minecraft link for " + discordUser.getAsMention()
					+ " with Minecraft account `" + minecraftId + "` (Baseline account `" + accountId + "`).");
		} else {
			reply(event, "Linked " + discordUser.getAsMention() + " to Minecraft account `"
					+ minecraftId + "` (Baseline account `" + accountId + "`).");
		}
	}

	private void unlinkChannel(SlashCommandInteractionEvent event) throws SQLException {
		String channel = event.getOption("baseline-channel").getAsString();
		if (context.accounts().unlinkDiscordChannel(channel)) {
			reply(event, "Removed the Discord channel link for Baseline `" + channel + "`.");
		} else {
			reply(event, "No Discord channel link exists for Baseline `" + channel + "`.");
		}
	}

	private void unlinkRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference role = BaselineRoleReference.parse(
				event.getOption("baseline-role").getAsString());
		if (context.accounts().unlinkDiscordRole(role.serverId(), role.roleId())) {
			reply(event, "Removed the Discord role link for Baseline `"
					+ BaselineRoleReference.format(role.serverId(), role.roleId()) + "`.");
		} else {
			reply(event, "No Discord role link exists for Baseline `"
					+ BaselineRoleReference.format(role.serverId(), role.roleId()) + "`.");
		}
	}

	private void unlinkAccount(SlashCommandInteractionEvent event) throws SQLException {
		String discordId = event.getOption("discord-user").getAsUser().getId();
		AccountStore.LinkedAccount account = context.accounts().find("discord", discordId);
		if (account == null) {
			reply(event, "That Discord user is not linked to a Baseline account.");
			return;
		}
		context.accounts().unlink(account.id(), "discord", discordId);
		reply(event, "Unlinked " + event.getOption("discord-user").getAsUser().getAsMention()
				+ " from Baseline; other account links and roles were preserved.");
	}

	private void linkParentRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference child = BaselineRoleReference.parse(
				event.getOption("child-role").getAsString());
		BaselineRoleReference parent = BaselineRoleReference.parse(
				event.getOption("parent-role").getAsString());
		context.accounts().setRoleParent(
				child.serverId(), child.roleId(), parent.serverId(), parent.roleId());
		reply(event, "Baseline role `" + BaselineRoleReference.format(child.serverId(), child.roleId())
				+ "` now inherits `" + BaselineRoleReference.format(parent.serverId(), parent.roleId()) + "`.");
	}

	private void unlinkParentRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference child = BaselineRoleReference.parse(
				event.getOption("child-role").getAsString());
		if (context.accounts().removeRoleParent(child.serverId(), child.roleId())) {
			reply(event, "Removed the parent role from Baseline `"
					+ BaselineRoleReference.format(child.serverId(), child.roleId()) + "`.");
		} else {
			reply(event, "Baseline `" + BaselineRoleReference.format(child.serverId(), child.roleId())
					+ "` has no parent role.");
		}
	}

	private void validateBaselineChannel(String channel) throws SQLException {
		if (channel == null || channel.indexOf('/') <= 0
				|| channel.indexOf('/') != channel.lastIndexOf('/')) {
			throw new IllegalArgumentException("Baseline channel must use prefix/channel-name format");
		}
		if (channel.equals(context.globalChannel())) {
			return;
		}
		int separator = channel.indexOf('/');
		String scope = channel.substring(0, separator);
		String generalName = context.globalChannel().substring(context.globalChannel().indexOf('/') + 1);
		boolean configuredScope = context.serverScopes().containsValue(scope);
		boolean registeredDefaultScope = !context.serverScopes().containsKey(scope)
				&& context.accounts().isRegisteredServer(scope);
		if (!BaselineProtocol.isValidServerId(scope) || !channel.substring(separator + 1).equals(generalName)
				|| (!configuredScope && !registeredDefaultScope)) {
			throw new IllegalArgumentException("Baseline channel must use the configured general name and a "
					+ "configured or registered local scope");
		}
	}

	private static void reply(SlashCommandInteractionEvent event, String message) {
		event.reply(message).setEphemeral(true).queue();
	}
}
