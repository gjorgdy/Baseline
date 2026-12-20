package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselinePlatform;
import eu.hexasis.baseline.stats.BaselineStatistics;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.Webhook;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandGroupData;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.CompletableFuture;
import java.util.UUID;
import java.util.function.Function;

final class AdminCommands extends ListenerAdapter {
	private final Context context;
	private final AccountSynchronizer synchronizer;
	private final GameProfileResolver profileResolver;
	private boolean commandsRegistered;

	AdminCommands(Context context, AccountSynchronizer synchronizer,
			GameProfileResolver profileResolver) {
		this.context = context;
		this.synchronizer = synchronizer;
		this.profileResolver = profileResolver;
	}

	synchronized void register() {
		if (commandsRegistered) {
			return;
		}
		commandsRegistered = true;
		context.guild().updateCommands()
				.addCommands(commandDefinitions())
				.queue(ignored -> { },
						failure -> {
							synchronized (AdminCommands.this) {
								commandsRegistered = false;
							}
							context.warnings().warnDiscordFailure("register slash commands", failure);
						});
	}

	static List<SlashCommandData> commandDefinitions() {
		return List.of(baselineCommand(), statisticsCommand(), serverCommand());
	}

	static SlashCommandData baselineCommand() {
		return Commands.slash("baseline", "Manage server accounts, roles, and channel mappings")
				.addSubcommandGroups(channelCommands(true, false), accountCommands(), roleCommands());
	}

	static SlashCommandData statisticsCommand() {
		return Commands.slash("stats", "Show account and Discord-link statistics");
	}

	static MessageEmbed statisticsEmbed(BaselineStatistics statistics) {
		return new EmbedBuilder()
				.setTitle("Integration statistics")
				.setColor(new Color(0x5865F2))
				.addField("Linked accounts", Long.toString(statistics.linkedAccounts()), true)
				.addField("Linked channels", Long.toString(statistics.linkedChannels()), true)
				.addField("Linked roles", Long.toString(statistics.linkedRoles()), true)
				.addField("Parent roles", Long.toString(statistics.parentRoles()), true)
				.build();
	}

	static SlashCommandData serverCommand() {
		return Commands.slash("server", "Manage a registered server's Discord chat channel")
				.addSubcommandGroups(channelCommands(false, true));
	}

	private static SubcommandGroupData channelCommands(boolean includeBaselineChannel, boolean includeServerId) {
		SubcommandData link = new SubcommandData("link", "Link a channel to a Discord text channel");
		if (includeServerId) {
			link.addOptions(serverIdOption());
		}
		if (includeBaselineChannel) {
			link.addOptions(new OptionData(OptionType.STRING, "baseline-channel",
                "Channel, e.g. */general or survival/general", true).setAutoComplete(true));
		}
		link.addOptions(new OptionData(OptionType.CHANNEL, "discord-channel",
				"Discord text channel", true).setChannelTypes(ChannelType.TEXT));
		link.addOptions(new OptionData(OptionType.STRING, "display-name",
				"Optional channel display name", false).setMinLength(1).setMaxLength(100));
		SubcommandData unlink = new SubcommandData("unlink", "Remove this channel's Discord link");
		if (includeServerId) {
			unlink.addOptions(serverIdOption());
		}
		if (includeBaselineChannel) {
			unlink.addOptions(new OptionData(OptionType.STRING, "baseline-channel",
                "Channel identifier", true).setAutoComplete(true));
		}
		SubcommandData list = new SubcommandData("list", "List mapped Discord channels");
		if (includeServerId) {
			list.addOptions(serverIdOption());
		}
		return new SubcommandGroupData("channel", "Manage chat channel mappings")
				.addSubcommands(link, unlink, list);
	}

	private static OptionData serverIdOption() {
		return new OptionData(OptionType.STRING, "server-id", "Registered server", true)
				.setAutoComplete(true);
	}

	private static SubcommandGroupData accountCommands() {
		SubcommandData link = new SubcommandData("link",
				"Link a Discord user and game username; creates an account if needed")
				.addOptions(
						new OptionData(OptionType.USER, "discord-user", "Discord user", true),
						platformOption(),
						new OptionData(OptionType.STRING, "platform-username", "Game player username", true)
								.setMinLength(1).setMaxLength(64));
		SubcommandData linkId = new SubcommandData("link-id",
				"Link a Discord user and game player UUID; creates an account if needed")
				.addOptions(
						new OptionData(OptionType.USER, "discord-user", "Discord user", true),
						platformOption(),
						new OptionData(OptionType.STRING, "platform-id", "Game player UUID", true)
								.setMinLength(36).setMaxLength(36));
		SubcommandData unlink = new SubcommandData("unlink", "Unlink a game identity by username or UUID")
				.addOptions(
						platformOption(),
						new OptionData(OptionType.STRING, "platform-name", "Game player username", false)
								.setMinLength(1).setMaxLength(64),
						new OptionData(OptionType.STRING, "platform-uuid", "Game player UUID", false)
								.setMinLength(36).setMaxLength(36));
		SubcommandData unlinkFor = new SubcommandData("unlink-for", "Unlink a game identity from a Discord user's account")
				.addOptions(
						new OptionData(OptionType.USER, "discord-user", "Discord user", true),
						platformOption());
		SubcommandData importMembers = new SubcommandData("import", "Import Discord guild members as accounts")
				.addOptions(
						new OptionData(OptionType.ROLE, "role", "Only import members with this Discord role", false),
						new OptionData(OptionType.BOOLEAN, "link-minecraft",
								"Link Minecraft accounts matching Discord nicknames", false));
		return new SubcommandGroupData("account", "Manage linked accounts")
				.addSubcommands(link, linkId, unlink, unlinkFor, importMembers);
	}

	private static OptionData platformOption() {
		return new OptionData(OptionType.STRING, "platform", "Game platform", true).setAutoComplete(true);
	}

	private static SubcommandGroupData roleCommands() {
		SubcommandData link = new SubcommandData("link", "Map a role to a Discord role")
				.addOptions(
						new OptionData(OptionType.STRING, "baseline-role",
                            "Role, e.g. survival/moderator or */member for a global role", true).setAutoComplete(true),
						new OptionData(OptionType.ROLE, "discord-role", "Discord role", true));
		SubcommandData unlink = new SubcommandData("unlink", "Remove a role-to-Discord link")
				.addOptions(new OptionData(OptionType.STRING, "baseline-role",
						"Role, e.g. survival/moderator or */member", true).setAutoComplete(true));
		SubcommandData parent = new SubcommandData("parent", "Make a role inherit another role")
				.addOptions(
						new OptionData(OptionType.STRING, "child-role", "Child role, e.g. survival/helper", true)
								.setAutoComplete(true),
						new OptionData(OptionType.STRING, "parent-role", "Parent role, e.g. survival/member", true)
								.setAutoComplete(true));
		SubcommandData parentUnlink = new SubcommandData("parent-unlink", "Remove a role's parent relation")
				.addOptions(new OptionData(OptionType.STRING, "child-role",
						"Child role, e.g. survival/helper", true).setAutoComplete(true));
		return new SubcommandGroupData("role", "Manage roles")
				.addSubcommands(link, unlink, parent, parentUnlink);
	}

	static List<Command.Choice> availableServerChoices(Map<String, String> serverDisplayNames, String currentInput) {
		String query = currentInput == null ? "" : currentInput.toLowerCase(Locale.ROOT);
		return serverDisplayNames.entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).contains(query)
						|| entry.getValue().toLowerCase(Locale.ROOT).contains(query))
				.limit(25)
				.map(entry -> new Command.Choice(
						serverChoiceLabel(entry.getKey(), entry.getValue()), serverSelectionValue(entry.getKey())))
				.toList();
	}

	static String serverIdForSelection(Map<String, String> serverDisplayNames, String selection) {
		return serverDisplayNames.keySet().stream()
				.filter(serverId -> serverSelectionValue(serverId).equals(selection))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Select a registered server from autocomplete."));
	}

	static List<Command.Choice> availablePlatformChoices(List<String> registeredPlatforms, String currentInput) {
		String query = currentInput == null ? "" : currentInput.toLowerCase(Locale.ROOT);
		return registeredPlatforms.stream()
				.map(BaselinePlatform::fromId)
				.distinct()
				.sorted(Comparator.comparing(BaselinePlatform::id))
				.filter(platform -> platform.id().contains(query)
						|| platform.displayName().toLowerCase(Locale.ROOT).contains(query))
				.limit(25)
				.map(platform -> new Command.Choice(platform.displayName(), platform.id()))
				.toList();
	}

	static String registeredPlatform(List<String> registeredPlatforms, String selection) {
		BaselinePlatform selected;
		try {
			selected = BaselinePlatform.fromId(selection);
		} catch (IllegalArgumentException failure) {
			throw new IllegalArgumentException("Select a platform associated with a registered server.", failure);
		}
		boolean available = registeredPlatforms.stream()
				.map(BaselinePlatform::fromId)
				.anyMatch(platform -> platform == selected);
		if (!available) {
			throw new IllegalArgumentException("Select a platform associated with a registered server.");
		}
		return selected.id();
	}

	private static String serverSelectionValue(String serverId) {
		return UUID.nameUUIDFromBytes(("baseline-server:" + serverId).getBytes(StandardCharsets.UTF_8)).toString();
	}

	private static String serverChoiceLabel(String serverId, String displayName) {
		if (serverId.length() > 96) {
			return serverId.substring(0, 87) + "-" + serverSelectionValue(serverId).substring(0, 12);
		}
		String suffix = " (" + serverId + ")";
		return displayName.substring(0, Math.min(displayName.length(), 100 - suffix.length())) + suffix;
	}

	static String localChannel(String serverId, String globalChannel) {
		String generalName = globalChannel.substring(globalChannel.indexOf('/') + 1);
		return new BaselineChannelReference(serverId, generalName).format();
	}

	static List<String> availableBaselineChannels(List<BaselineChannelReference> channels) {
		return channels.stream().map(BaselineChannelReference::format).distinct().sorted().toList();
	}

	static List<String> availableRoleReferences(List<BaselineRoleReference> roles) {
		return roles.stream()
				.map(role -> BaselineRoleReference.format(role.serverId(), role.roleId()))
				.sorted()
				.toList();
	}

	static List<String> matchingSuggestions(List<String> availableChoices, String currentInput) {
		String query = currentInput == null ? "" : currentInput.toLowerCase(Locale.ROOT);
		return availableChoices.stream()
				.filter(choice -> choice.length() <= 100)
				.filter(choice -> choice.toLowerCase(Locale.ROOT).contains(query))
				.distinct()
				.sorted()
				.limit(25)
				.toList();
	}

	static List<String> channelMappingPages(
			Map<String, AccountStore.ChannelMapping> mappings, Function<String, String> channelReference) {
		if (mappings.isEmpty()) {
			return List.of("No Discord channel mappings are configured.");
		}
		List<String> pages = new ArrayList<>();
		StringBuilder page = new StringBuilder("Discord channel mappings:");
		for (Map.Entry<String, AccountStore.ChannelMapping> entry : mappings.entrySet().stream()
				.sorted(Map.Entry.comparingByKey()).toList()) {
			String line = "\n`" + entry.getKey() + "` → " + channelReference.apply(entry.getValue().channelId());
			if (page.length() + line.length() > 1_800) {
				pages.add(page.toString());
				page = new StringBuilder("Discord channel mappings (continued):");
			}
			page.append(line);
		}
		pages.add(page.toString());
		return List.copyOf(pages);
	}

	@Override
	public void onCommandAutoCompleteInteraction(CommandAutoCompleteInteractionEvent event) {
		if (!event.isFromGuild()
				|| !event.getGuild().getId().equals(context.configuration().guildId())
				|| !context.configuration().adminUserIds().contains(event.getUser().getId())) {
			event.replyChoices(List.of()).queue();
			return;
		}
		context.eventTasks().execute("load autocomplete suggestions", () -> {
			String currentInput = event.getFocusedOption().getValue();
			List<Command.Choice> suggestions = switch (event.getFocusedOption().getName()) {
				case "server-id" -> availableServerChoices(context.accounts().serverDisplayNames(), currentInput);
				case "platform" -> availablePlatformChoices(
						context.accounts().registeredServerPlatforms(), currentInput);
				case "baseline-channel" -> stringChoices(matchingSuggestions(availableBaselineChannels(
						context.accounts().baselineChannels()), currentInput));
				case "baseline-role", "child-role", "parent-role" -> stringChoices(matchingSuggestions(
						availableRoleReferences(context.accounts().baselineRoleReferences()), currentInput));
				default -> List.of();
			};
			event.replyChoices(suggestions)
					.queue(ignored -> { }, failure -> context.warnings().warnDiscordFailure(
                        "reply to autocomplete", failure));
		}, failure -> event.replyChoices(List.of()).queue(
				ignored -> { }, responseFailure -> context.warnings().warnDiscordFailure(
						"reply to autocomplete", responseFailure)));
	}

	private static List<Command.Choice> stringChoices(List<String> choices) {
		return choices.stream().map(choice -> new Command.Choice(choice, choice)).toList();
	}

	@Override
	public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
		if (!event.getName().equals("baseline") && !event.getName().equals("stats")
				&& !event.getName().equals("server")) {
			return;
		}
		if (!event.isFromGuild() || !event.getGuild().getId().equals(context.configuration().guildId())) {
			reply(event, "This command is only available in the configured guild.");
			return;
		}
		if (!context.configuration().adminUserIds().contains(event.getUser().getId())) {
			reply(event, "You are not authorized to administer the Discord integration.");
			return;
		}
		event.deferReply(true).queue(ignored -> context.eventTasks().execute(
				"process Discord admin command " + event.getName(),
				() -> processSlashCommand(event),
				failure -> event.getHook().editOriginal("Command failed: " + failure.getMessage()).queue(
						ignoredReply -> { }, replyFailure -> context.warnings().warnDiscordFailure(
								"report Discord command failure", replyFailure))),
			failure -> context.warnings().warnDiscordFailure("acknowledge Discord admin command", failure));
	}

	private void processSlashCommand(SlashCommandInteractionEvent event) throws SQLException {
		try {
			if (event.getName().equals("stats")) {
				event.getHook().editOriginalEmbeds(statisticsEmbed(context.accounts().statistics())).queue();
				return;
			}
			String serverId = event.getName().equals("server")
					? serverIdForSelection(context.accounts().serverDisplayNames(), event.getOption("server-id").getAsString())
					: null;
			if (serverId != null) {
				context.accounts().serverDisplayName(serverId);
			}
			String group = event.getSubcommandGroup();
			String command = event.getSubcommandName();
			if ("channel".equals(group)) {
				handleChannelCommand(event, serverId, command);
			} else if (event.getName().equals("baseline") && "account".equals(group)) {
					switch (command) {
					case "link" -> linkAccountByUsername(event);
					case "link-id" -> linkAccountById(event);
					case "unlink" -> unlinkPlatformAccount(event);
					case "unlink-for" -> unlinkPlatformForDiscordUser(event);
					case "import" -> importGuildMembers(event);
					default -> reply(event, "Unknown account command.");
				}
			} else if (event.getName().equals("baseline") && "role".equals(group)) {
				switch (command) {
					case "link" -> linkRole(event);
					case "unlink" -> unlinkRole(event);
					case "parent" -> linkParentRole(event);
					case "parent-unlink" -> unlinkParentRole(event);
					default -> reply(event, "Unknown role command.");
				}
			} else {
				reply(event, "Unknown command.");
			}
		} catch (IllegalArgumentException e) {
			reply(event, "Command failed: " + e.getMessage());
		}
	}

	private void handleChannelCommand(SlashCommandInteractionEvent event, String serverId, String command)
			throws SQLException {
		if (!event.getName().equals("baseline") && serverId == null) {
			reply(event, "This server is no longer registered.");
			return;
		}
		String baselineChannel = serverId == null
				? null
				: localChannel(serverId, context.globalChannel());
		switch (command) {
			case "link" -> linkChannel(event, serverId == null
					? event.getOption("baseline-channel").getAsString()
					: baselineChannel);
			case "unlink" -> unlinkChannel(event, serverId == null
					? event.getOption("baseline-channel").getAsString()
					: baselineChannel);
			case "list" -> listChannels(event, serverId, baselineChannel);
			default -> reply(event, "Unknown channel command.");
		}
	}

	private void listChannels(SlashCommandInteractionEvent event, String serverId, String baselineChannel)
			throws SQLException {
		Map<String, AccountStore.ChannelMapping> mappings = context.accounts().discordChannelMappings();
		if (serverId != null) {
			AccountStore.ChannelMapping mapping = mappings.get(baselineChannel);
			if (mapping == null) {
				reply(event, "No Discord channel link exists for `" + baselineChannel + "`.");
				return;
			}
			mappings = Map.of(baselineChannel, mapping);
		}
		List<String> pages = channelMappingPages(mappings, channelId -> {
			TextChannel channel = context.guild().getTextChannelById(channelId);
			return channel == null ? "`" + channelId + "` (unavailable)" : channel.getAsMention();
		});
		reply(event, pages.get(0));
		pages.subList(1, pages.size())
				.forEach(page -> event.getHook().sendMessage(page).setEphemeral(true).queue());
	}

	private void linkChannel(SlashCommandInteractionEvent event, String baselineChannel) throws SQLException {
		BaselineChannelReference reference = validateBaselineChannel(baselineChannel);
		TextChannel target = event.getOption("discord-channel").getAsChannel().asTextChannel();
		context.warnings().checkChannel(target);
		String webhookName = reference.serverId() == null
				? "Network" : context.accounts().serverDisplayName(reference.serverId());
		if (webhookName.length() > 100) {
			webhookName = webhookName.substring(0, 100);
		}
		String configuredWebhookName = webhookName;
		String displayName = event.getOption("display-name") == null
				? null : event.getOption("display-name").getAsString();
		target.createWebhook(configuredWebhookName).queue(
				webhook -> persistChannelWebhook(event, reference, displayName, target, webhook),
				failure -> {
					context.warnings().warnDiscordFailure(
							"create webhook in #" + target.getName(), failure);
					event.getHook().editOriginal("Could not create a webhook in " + target.getAsMention()
							+ ". Grant the bot **Manage Webhooks** for this channel and try again.").queue();
				});
	}

	CompletableFuture<Boolean> linkChannelFromAdminPanel(String baselineChannel, String discordChannelId)
			throws SQLException {
		return linkChannelFromAdminPanel(baselineChannel, discordChannelId, null);
	}

	CompletableFuture<Boolean> linkChannelFromAdminPanel(
			String baselineChannel, String discordChannelId, String displayName) throws SQLException {
		BaselineChannelReference reference = validateBaselineChannel(baselineChannel);
		TextChannel target = context.guild().getTextChannelById(discordChannelId);
		if (target == null) {
			throw new IllegalArgumentException("Discord text channel was not found in the configured guild");
		}
		context.warnings().checkChannel(target);
		String webhookName = reference.serverId() == null
				? "Network" : context.accounts().serverDisplayName(reference.serverId());
		String configuredWebhookName = webhookName.length() > 100
				? webhookName.substring(0, 100) : webhookName;
		return target.createWebhook(configuredWebhookName).submit().thenApply(webhook -> {
			String token = webhook.getToken();
			if (token == null || token.isBlank()) {
				webhook.delete().queue();
				throw new java.util.concurrent.CompletionException(
						new IllegalStateException("Discord did not return a usable webhook token"));
			}
			try {
				return context.accounts().linkDiscordChannel(
						reference.serverId(), reference.channelId(), displayName,
						target.getId(), webhook.getId(), token);
			} catch (SQLException | IllegalArgumentException exception) {
				webhook.delete().queue();
				throw new java.util.concurrent.CompletionException(exception);
			}
		});
	}

	CompletableFuture<AccountStore.LinkResult> linkAccountFromAdminPanel(String discordUserId, UUID minecraftId) {
		return context.guild().getJDA().retrieveUserById(discordUserId).submit().thenApply(user -> {
			if (user.isBot()) {
				throw new java.util.concurrent.CompletionException(new IllegalArgumentException(
						"A Discord bot user cannot be linked to a player account"));
			}
			try {
				return linkDiscordUser(user.getId(), "minecraft", minecraftId);
			} catch (SQLException exception) {
				throw new java.util.concurrent.CompletionException(exception);
			}
		});
	}

	private void persistChannelWebhook(SlashCommandInteractionEvent event, BaselineChannelReference reference,
			String displayName, TextChannel channel, Webhook webhook) {
		String token = webhook.getToken();
		if (token == null || token.isBlank()) {
			context.warnings().warn("Discord created webhook " + webhook.getId()
					+ " without returning its token; the channel mapping was not saved.");
			webhook.delete().queue();
			event.getHook().editOriginal("Discord did not return a usable webhook token; the mapping was not saved.")
					.queue();
			return;
		}
		String channelReference = reference.format(context.accounts().globalServerId());
		context.eventTasks().execute("save Discord webhook mapping for channel " + channelReference, () -> {
			boolean replaced = context.accounts().linkDiscordChannel(
				reference.serverId(), reference.channelId(), displayName,
					channel.getId(), webhook.getId(), token);
			System.out.printf("Discord admin %s linked %s to #%s using webhook %s%n",
					event.getUser().getId(), channelReference, channel.getName(), webhook.getId());
			String message = replaced ? "Replaced the existing Discord channel mapping for `"
					+ channelReference + "` with " : "Linked `" + channelReference + "` to ";
			event.getHook().editOriginal(message + channel.getAsMention() + " with a dedicated webhook.").queue();
		}, failure -> {
			webhook.delete().queue(
					ignored -> { },
					deletionFailure -> context.warnings().warnDiscordFailure(
							"remove an unlinked webhook from #" + channel.getName(), deletionFailure));
			event.getHook().editOriginal("Could not save the webhook mapping: " + failure.getMessage()).queue(
					ignored -> { }, responseFailure -> context.warnings().warnDiscordFailure(
							"report Discord webhook mapping failure", responseFailure));
		});
	}

	private void linkRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference baselineRole = parseRoleReference(event.getOption("baseline-role").getAsString());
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
		String roleReference = formatRoleReference(baselineRole);
		System.out.printf("Discord admin %s linked role %s to %s (%s)%n",
				event.getUser().getId(), roleReference, target.getName(), target.getId());
		String reply = created
				? "Created role `" + roleReference
						+ "` from **" + target.getName() + "** and linked it."
				: (replaced ? "Replaced the existing Discord role mapping for role `"
						: "Linked role `") + roleReference
						+ "` to **" + target.getName() + "**.";
		reply(event, reply);
	}

	private void linkAccountById(SlashCommandInteractionEvent event) throws SQLException {
		User discordUser = event.getOption("discord-user").getAsUser();
		if (discordUser.isBot()) {
			throw new IllegalArgumentException("A Discord bot user cannot be linked to a player account");
		}
		String platform = selectedPlatform(event);
		UUID playerId = parseCanonicalUuid(event.getOption("platform-id").getAsString(), "Platform ID");
		String displayPlatform = BaselinePlatform.fromId(platform).displayName();
		AccountStore.LinkResult result = linkDiscordUser(discordUser.getId(), platform, playerId);
		System.out.printf("Discord admin %s linked Discord user %s to %s %s (account %s)%n",
				event.getUser().getId(), discordUser.getId(), displayPlatform, playerId, result.accountId());
		reply(event, accountLinkMessage(discordUser, displayPlatform,
				displayPlatform + " account `" + playerId + "`", result));
	}

	private void linkAccountByUsername(SlashCommandInteractionEvent event) throws SQLException {
		User discordUser = event.getOption("discord-user").getAsUser();
		if (discordUser.isBot()) {
			throw new IllegalArgumentException("A Discord bot user cannot be linked to a player account");
		}
		String platform = selectedPlatform(event);
		String username = event.getOption("platform-username").getAsString();
		String displayPlatform = BaselinePlatform.fromId(platform).displayName();
		var hook = event.getHook();
		var profileLookup = profileResolver.resolve(platform, username);
		profileLookup.whenComplete((playerId, failure) -> {
			if (failure != null) {
				Throwable cause = rootCause(failure);
				String detail = cause.getMessage() == null || cause.getMessage().isBlank()
						? displayPlatform + " profile lookup failed" : cause.getMessage();
				context.warnings().warn("Could not resolve " + displayPlatform + " username " + username + ": " + detail);
				hook.editOriginal("Could not resolve " + displayPlatform + " username `" + username + "`: "
						+ detail).queue();
				return;
			}
			if (playerId.isEmpty()) {
				hook.editOriginal(displayPlatform + " username `" + username + "` was not found.").queue();
				return;
			}
			UUID resolvedPlayerId = playerId.get();
			context.eventTasks().execute("link Discord user " + discordUser.getId()
					+ " to " + displayPlatform + " username " + username, () -> {
				AccountStore.LinkResult result = linkDiscordUser(discordUser.getId(), platform, resolvedPlayerId);
				System.out.printf("Discord admin %s linked Discord user %s to %s username %s (%s; account %s)%n",
						event.getUser().getId(), discordUser.getId(), displayPlatform, username,
						resolvedPlayerId, result.accountId());
				String playerIdentity = displayPlatform + " username `" + username
						+ "` (UUID `" + resolvedPlayerId + "`)";
				hook.editOriginal(accountLinkMessage(discordUser, displayPlatform, playerIdentity, result)).queue();
			}, taskFailure -> hook.editOriginal("Command failed: " + taskFailure.getMessage()).queue(
					ignored -> { }, responseFailure -> context.warnings().warnDiscordFailure(
							"report Discord account-link failure", responseFailure)));
		});
	}

	private String selectedPlatform(SlashCommandInteractionEvent event) throws SQLException {
		return registeredPlatform(context.accounts().registeredServerPlatforms(),
				event.getOption("platform").getAsString());
	}

	private void unlinkPlatformAccount(SlashCommandInteractionEvent event) throws SQLException {
		String platform = selectedPlatform(event);
		var usernameOption = event.getOption("platform-name");
		var uuidOption = event.getOption("platform-uuid");
		String username = usernameOption == null ? null : usernameOption.getAsString();
		UUID suppliedPlayerId = uuidOption == null ? null
				: parseCanonicalUuid(uuidOption.getAsString(), "Platform UUID");
		if (username == null && suppliedPlayerId == null) {
			throw new IllegalArgumentException("Provide a platform name or UUID to unlink.");
		}
		if (username == null) {
			unlinkPlatformIdentity(event, platform, suppliedPlayerId, null);
			return;
		}

		String displayPlatform = BaselinePlatform.fromId(platform).displayName();
		profileResolver.resolve(platform, username).whenComplete((resolvedPlayerId, failure) -> {
			if (failure != null) {
				Throwable cause = rootCause(failure);
				String detail = cause.getMessage() == null || cause.getMessage().isBlank()
						? displayPlatform + " profile lookup failed" : cause.getMessage();
				context.warnings().warn("Could not resolve " + displayPlatform + " username " + username + ": " + detail);
				event.getHook().editOriginal("Could not resolve " + displayPlatform + " username `" + username + "`: "
						+ detail).queue();
				return;
			}
			if (resolvedPlayerId.isEmpty()) {
				event.getHook().editOriginal(displayPlatform + " username `" + username + "` was not found.").queue();
				return;
			}
			UUID playerId = resolvedPlayerId.get();
			context.eventTasks().execute("unlink " + displayPlatform + " username " + username, () -> {
				if (suppliedPlayerId != null && !suppliedPlayerId.equals(playerId)) {
					throw new IllegalArgumentException("The platform name and UUID identify different players.");
				}
				unlinkPlatformIdentity(event, platform, playerId, username);
			}, taskFailure -> event.getHook().editOriginal(
					"Command failed: " + taskFailure.getMessage()).queue());
		});
	}

	private void unlinkPlatformForDiscordUser(SlashCommandInteractionEvent event) throws SQLException {
		User discordUser = event.getOption("discord-user").getAsUser();
		String platform = selectedPlatform(event);
		AccountStore.LinkedAccount account = context.accounts().find("discord", discordUser.getId());
		if (account == null) {
			reply(event, "That Discord user is not linked to an account.");
			return;
		}
		AccountStore.Identity identity = account.identities().stream()
				.filter(candidate -> candidate.platform().equals(platform))
				.findFirst()
				.orElse(null);
		if (identity == null) {
			reply(event, discordUser.getAsMention() + " has no linked "
					+ BaselinePlatform.fromId(platform).displayName() + " identity.");
			return;
		}
		context.accounts().unlink(account.id(), platform, identity.externalId());
		reply(event, "Unlinked " + BaselinePlatform.fromId(platform).displayName() + " account `"
				+ identity.externalId() + "` from " + discordUser.getAsMention()
				+ "; the Discord account and other platform links were preserved.");
	}

	private void unlinkPlatformIdentity(
			SlashCommandInteractionEvent event, String platform, UUID playerId, String username) throws SQLException {
		AccountStore.LinkedAccount account = context.accounts().find(platform, playerId.toString());
		if (account == null) {
			String suppliedIdentity = username == null ? "UUID `" + playerId + "`"
					: "username `" + username + "` (UUID `" + playerId + "`)";
			reply(event, "No linked " + BaselinePlatform.fromId(platform).displayName()
					+ " identity was found for " + suppliedIdentity + ".");
			return;
		}
		context.accounts().unlink(account.id(), platform, playerId.toString());
		String suppliedIdentity = username == null ? "UUID `" + playerId + "`"
				: "username `" + username + "` (UUID `" + playerId + "`)";
		reply(event, "Unlinked " + BaselinePlatform.fromId(platform).displayName()
				+ " " + suppliedIdentity + "; other account links and roles were preserved.");
	}

	private static UUID parseCanonicalUuid(String value, String fieldName) {
		UUID playerId;
		try {
			playerId = UUID.fromString(value);
		} catch (IllegalArgumentException failure) {
			throw new IllegalArgumentException(fieldName + " must be a canonical UUID", failure);
		}
		if (!playerId.toString().equalsIgnoreCase(value)) {
			throw new IllegalArgumentException(fieldName + " must be a canonical UUID");
		}
		return playerId;
	}

	private void importGuildMembers(SlashCommandInteractionEvent event) {
		var roleOption = event.getOption("role");
		Role selectedRole = roleOption == null ? null : roleOption.getAsRole();
		var linkMinecraftOption = event.getOption("link-minecraft");
		boolean linkMinecraft = linkMinecraftOption != null && linkMinecraftOption.getAsBoolean();
		context.guild().loadMembers().onSuccess(members -> context.eventTasks().execute(
				"import Discord guild members",
				() -> editImportReply(event, importGuildMembers(members, selectedRole, linkMinecraft)),
				failure -> editImportReply(event, "Command failed: " + failure.getMessage())))
				.onError(failure -> {
					context.warnings().warnDiscordFailure("load guild members for import", failure);
					editImportReply(event, "Could not load Discord guild members: " + failure.getMessage());
				});
	}

	private String importGuildMembers(List<Member> members, Role selectedRole, boolean linkMinecraft)
			throws SQLException {
		int importedCount = 0;
		int linkedMinecraftCount = 0;
		int conflictingMinecraftCount = 0;
		for (Member member : members) {
			if (member.getUser().isBot() || (selectedRole != null && member.getRoles().stream()
					.noneMatch(role -> role.getId().equals(selectedRole.getId())))) {
				continue;
			}
			String discordId = member.getId();
			String nickname = member.getEffectiveName();
			if (linkMinecraft) {
				UUID minecraftId = resolveMinecraftNickname(discordId, nickname);
				if (minecraftId != null) {
					AccountStore.LinkedAccount discordAccount = context.accounts().find("discord", discordId);
					if (!hasIdentity(discordAccount, "minecraft", minecraftId.toString())) {
						AccountStore.LinkedAccount minecraftAccount = context.accounts().find(
								"minecraft", minecraftId.toString());
						if (canAutomaticallyLinkMinecraft(discordId, discordAccount, minecraftAccount)) {
							linkDiscordUser(discordId, "minecraft", minecraftId);
							linkedMinecraftCount++;
						} else {
							conflictingMinecraftCount++;
						}
					}
				}
			}
			context.accounts().ensureDiscordAccount(discordId);
			try {
				context.accounts().updateDiscordNickname(discordId, nickname);
			} catch (IllegalArgumentException failure) {
				context.warnings().warn("Could not import Discord nickname for " + discordId + ": "
						+ failure.getMessage());
			}
			importedCount++;
		}
		String filter = selectedRole == null ? "guild" : "members with role **" + selectedRole.getName() + "**";
		String summary = "Imported or updated " + importedCount + " " + filter + " Discord member account(s).";
		if (linkMinecraft) {
			summary += " Automatically linked " + linkedMinecraftCount + " Minecraft account(s) by nickname.";
			if (conflictingMinecraftCount > 0) {
				summary += " Skipped " + conflictingMinecraftCount
						+ " nickname match(es) that conflicted with existing identity links.";
			}
		}
		return summary;
	}

	private UUID resolveMinecraftNickname(String discordId, String nickname) {
		try {
			return profileResolver.resolve("minecraft", nickname).join().orElse(null);
		} catch (IllegalArgumentException invalidUsername) {
			return null;
		} catch (CompletionException failure) {
			Throwable cause = rootCause(failure);
			String detail = cause.getMessage() == null || cause.getMessage().isBlank()
					? "Minecraft profile lookup failed" : cause.getMessage();
			context.warnings().warn("Could not resolve Discord nickname for " + discordId + ": " + detail);
			return null;
		}
	}

	static boolean canAutomaticallyLinkMinecraft(String discordId,
			AccountStore.LinkedAccount discordAccount, AccountStore.LinkedAccount minecraftAccount) {
		if (discordAccount != null && discordAccount.identities().stream()
				.anyMatch(identity -> identity.platform().equals("minecraft"))) {
			return false;
		}
		return minecraftAccount == null || minecraftAccount.identities().stream()
				.noneMatch(identity -> identity.platform().equals("discord")
						&& !identity.externalId().equals(discordId));
	}

	private static boolean hasIdentity(AccountStore.LinkedAccount account, String platform, String externalId) {
		return account != null && account.identities().stream()
				.anyMatch(identity -> identity.platform().equals(platform) && identity.externalId().equals(externalId));
	}

	private void editImportReply(SlashCommandInteractionEvent event, String message) {
		event.getHook().editOriginal(message).queue(ignored -> { },
				failure -> context.warnings().warnDiscordFailure("reply to guild member import", failure));
	}

	private AccountStore.LinkResult linkDiscordUser(String discordId, String platform, UUID playerId)
			throws SQLException {
		synchronizer.beginSynchronizationBatch();
		AccountStore.LinkResult result;
		try {
			result = switch (platform) {
				case "minecraft" -> context.accounts().linkDiscordToMinecraft(discordId, playerId);
				case "hytale" -> context.accounts().linkDiscordToHytale(discordId, playerId);
				default -> throw new IllegalArgumentException("Platform must be minecraft or hytale");
			};
		} catch (SQLException | RuntimeException e) {
			synchronizer.endSynchronizationBatch();
			throw e;
		}
		synchronizer.synchronizeLinkedAccount(discordId);
		return result;
	}

	private static String accountLinkMessage(
			User discordUser, String platform, String gameIdentity, AccountStore.LinkResult result) {
		String message = result.replacedAccountId() != null
				? "Replaced the existing " + platform + " link for " + discordUser.getAsMention() + " with "
				: "Linked " + discordUser.getAsMention() + " to ";
		return message + gameIdentity + " (account `" + result.accountId() + "`).";
	}

	private static Throwable rootCause(Throwable failure) {
		Throwable cause = failure;
		while ((cause instanceof CompletionException || cause instanceof ExecutionException)
				&& cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause;
	}

	private void unlinkChannel(SlashCommandInteractionEvent event, String channel) throws SQLException {
		BaselineChannelReference reference = validateBaselineChannel(channel);
		if (context.accounts().unlinkDiscordChannel(reference.serverId(), reference.channelId())) {
			reply(event, "Removed the Discord channel link for `" + reference.format(context.accounts().globalServerId()) + "`.");
		} else {
			reply(event, "No Discord channel link exists for `"
					+ reference.format(context.accounts().globalServerId()) + "`.");
		}
	}

	private void unlinkRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference role = parseRoleReference(event.getOption("baseline-role").getAsString());
		if (context.accounts().unlinkDiscordRole(role.serverId(), role.roleId())) {
			reply(event, "Removed the Discord role link for `" + formatRoleReference(role) + "`.");
		} else {
			reply(event, "No Discord role link exists for `" + formatRoleReference(role) + "`.");
		}
	}

	private void linkParentRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference child = parseRoleReference(event.getOption("child-role").getAsString());
		BaselineRoleReference parent = parseRoleReference(event.getOption("parent-role").getAsString());
		context.accounts().setRoleParent(
				child.serverId(), child.roleId(), parent.serverId(), parent.roleId());
		reply(event, "Role `" + formatRoleReference(child)
				+ "` now inherits `" + formatRoleReference(parent) + "`.");
	}

	private void unlinkParentRole(SlashCommandInteractionEvent event) throws SQLException {
		BaselineRoleReference child = parseRoleReference(event.getOption("child-role").getAsString());
		if (context.accounts().removeRoleParent(child.serverId(), child.roleId())) {
			reply(event, "Removed the parent role from `" + formatRoleReference(child) + "`.");
		} else {
			reply(event, "`" + formatRoleReference(child) + "` has no parent role.");
		}
	}

	private BaselineChannelReference validateBaselineChannel(String channel) throws SQLException {
		BaselineChannelReference reference = BaselineChannelReference.parse(
				channel, context.globalChannel(), context.accounts().globalServerId());
		if (reference.serverId() != null && !context.accounts().isRegisteredServer(reference.serverId())) {
			throw new IllegalArgumentException("Channel must belong to a registered server ID");
		}
		return reference;
	}

	private BaselineRoleReference parseRoleReference(String reference) {
		return BaselineRoleReference.parse(reference, context.accounts().globalServerId());
	}

	private String formatRoleReference(BaselineRoleReference reference) {
		return BaselineRoleReference.format(reference.serverId() == null
				? context.accounts().globalServerId() : reference.serverId(), reference.roleId());
	}

	private static void reply(SlashCommandInteractionEvent event, String message) {
		if (event.isAcknowledged()) {
			event.getHook().editOriginal(message).queue();
		} else {
			event.reply(message).setEphemeral(true).queue();
		}
	}
}
