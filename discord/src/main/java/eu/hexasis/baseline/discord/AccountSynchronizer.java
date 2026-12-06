package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleAddEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRemoveEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleRemoveEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

final class AccountSynchronizer extends ListenerAdapter implements AutoCloseable {
	private final Context context;
	private final Set<UUID> deferredAccountSyncs = new HashSet<>();
	private int synchronizationBatchDepth;
	private ScheduledExecutorService reconciler;

	AccountSynchronizer(Context context) {
		this.context = context;
	}

	void start() {
		synchronizeMappedRoleDefinitions();
		if (!context.guild().getSelfMember().hasPermission(Permission.MANAGE_ROLES)) {
			context.warnings().warn("Bot lacks Manage Roles; mapped Baseline roles cannot be synchronized.");
		}
		if (!context.guild().getSelfMember().hasPermission(Permission.NICKNAME_MANAGE)) {
			context.warnings().warn("Bot lacks Manage Nicknames; Baseline account nicknames cannot be synchronized.");
		}
		warnMappedPermissions();
		reconcile();
		reconciler = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "baseline-discord-reconcile");
			thread.setDaemon(true);
			return thread;
		});
		reconciler.scheduleWithFixedDelay(this::reconcile, 5, 5, TimeUnit.MINUTES);
	}

	private void synchronizeMappedRoleDefinitions() {
		Map<String, String> mappings;
		try {
			mappings = context.accounts().discordRoleMappings();
		} catch (SQLException e) {
			context.warnings().warn("Could not load mapped Discord roles: " + e.getMessage());
			return;
		}
		int updated = 0;
		for (Map.Entry<String, String> mapping : mappings.entrySet()) {
			BaselineRoleReference baselineRole;
			try {
				baselineRole = BaselineRoleReference.parse(mapping.getKey());
			} catch (IllegalArgumentException e) {
				context.warnings().warn("Ignoring invalid Baseline role mapping key: " + mapping.getKey());
				continue;
			}
			Role discordRole = context.guild().getRoleById(mapping.getValue());
			if (discordRole == null) {
				context.warnings().warn("Mapped Discord role " + mapping.getValue() + " no longer exists.");
				continue;
			}
			java.awt.Color discordColor = discordRole.getColor();
			String color = discordColor == null ? null
					: String.format(java.util.Locale.ROOT, "#%06X", discordColor.getRGB() & 0xFFFFFF);
			try {
				if (context.accounts().synchronizeRoleDefinition(
						baselineRole.serverId(), baselineRole.roleId(), discordRole.getName(), color)) {
					updated++;
				}
			} catch (SQLException e) {
				context.warnings().warn("Could not synchronize Baseline role "
						+ mapping.getKey() + ": " + e.getMessage());
				return;
			} catch (IllegalArgumentException e) {
				context.warnings().warn("Could not synchronize Baseline role "
						+ mapping.getKey() + ": " + e.getMessage());
			}
		}
		System.out.printf("Checked %d mapped Discord roles; synchronized %d Baseline role definitions%n",
				mappings.size(), updated);
	}

	void synchronize(UUID accountId) {
		synchronized (this) {
			if (synchronizationBatchDepth > 0) {
				deferredAccountSyncs.add(accountId);
				return;
			}
		}
		try {
			AccountStore.LinkedAccount account = context.accounts().find(accountId);
			if (account != null) {
				synchronize(account);
			}
		} catch (SQLException e) {
			context.warnings().warn("Could not load Baseline account " + accountId
					+ " for Discord sync: " + e.getMessage());
		}
	}

	synchronized void beginSynchronizationBatch() {
		synchronizationBatchDepth++;
	}

	void endSynchronizationBatch() {
		Set<UUID> pending;
		synchronized (this) {
			if (synchronizationBatchDepth == 0) {
				throw new IllegalStateException("No Discord synchronization batch is active");
			}
			synchronizationBatchDepth--;
			if (synchronizationBatchDepth != 0) {
				return;
			}
			pending = Set.copyOf(deferredAccountSyncs);
			deferredAccountSyncs.clear();
		}
		pending.forEach(this::synchronize);
	}

	void synchronizeLinkedAccount(String discordId) {
		try {
			context.guild().retrieveMemberById(discordId).queue(
					member -> {
						try {
							String nickname = member.getNickname() == null
									? member.getUser().getEffectiveName() : member.getNickname();
							context.accounts().updateDiscordNickname(discordId, nickname);
							synchronizeNewDiscordRoles(discordId, member.getRoles());
							AccountStore.LinkedAccount account = context.accounts().find("discord", discordId);
							if (account != null) {
								synchronizeMember(account, member);
							}
						} catch (SQLException | RuntimeException e) {
							context.warnings().warn("Could not synchronize linked Discord member "
									+ discordId + ": " + e.getMessage());
						} finally {
							endSynchronizationBatch();
						}
					},
					failure -> {
						context.warnings().warnDiscordFailure("find linked Discord member " + discordId, failure);
						endSynchronizationBatch();
					});
		} catch (RuntimeException e) {
			endSynchronizationBatch();
			throw e;
		}
	}

	void synchronizeMappedRole(String discordRoleId) {
		try {
			for (AccountStore.LinkedAccount account : context.accounts().list()) {
				String discordId = account.identities().stream()
						.filter(identity -> identity.platform().equals("discord"))
						.map(AccountStore.Identity::externalId)
						.findFirst().orElse(null);
				if (discordId == null) {
					continue;
				}
				context.guild().retrieveMemberById(discordId).queue(member -> {
					if (member.getRoles().stream().anyMatch(role -> role.getId().equals(discordRoleId))) {
						synchronizeNewDiscordRoles(discordId, List.of(context.guild().getRoleById(discordRoleId)));
					}
					try {
						AccountStore.LinkedAccount refreshed = context.accounts().find(account.id());
						if (refreshed != null) {
							synchronizeMember(refreshed, member);
						}
					} catch (SQLException e) {
						context.warnings().warn("Could not reload Baseline account "
								+ account.id() + ": " + e.getMessage());
					}
				}, failure -> context.warnings().warnDiscordFailure(
						"find linked Discord member " + discordId, failure));
			}
		} catch (SQLException e) {
			context.warnings().warn("Could not list linked Baseline accounts: " + e.getMessage());
		}
	}

	@Override
	public void onGuildMemberRoleAdd(GuildMemberRoleAddEvent event) {
		if (!event.getGuild().getId().equals(context.configuration().guildId()) || event.getUser().isBot()) {
			return;
		}
		synchronizeNewDiscordRoles(event.getUser().getId(), event.getRoles());
	}

	@Override
	public void onGuildMemberRoleRemove(GuildMemberRoleRemoveEvent event) {
		if (!event.getGuild().getId().equals(context.configuration().guildId()) || event.getUser().isBot()) {
			return;
		}
		try {
			AccountStore.LinkedAccount account = context.accounts().find("discord", event.getUser().getId());
			if (account == null) {
				return;
			}
			Set<String> removedRoleIds = event.getRoles().stream()
					.map(Role::getId).collect(java.util.stream.Collectors.toSet());
			for (Map.Entry<String, String> mapping : context.accounts().discordRoleMappings().entrySet()) {
				if (!removedRoleIds.contains(mapping.getValue())) {
					continue;
				}
				BaselineRoleReference baselineRole = BaselineRoleReference.parse(mapping.getKey());
				context.accounts().revokeRoleIfPresent(
						account.id(), baselineRole.serverId(), baselineRole.roleId());
			}
			synchronize(account.id());
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not synchronize Discord role removals for user "
					+ event.getUser().getId() + ": " + e.getMessage());
		}
	}

	@Override
	public void onGuildMemberRemove(GuildMemberRemoveEvent event) {
		if (!event.getGuild().getId().equals(context.configuration().guildId()) || event.getUser().isBot()) {
			return;
		}
		String discordId = event.getUser().getId();
		try {
			AccountStore.LinkedAccount account = context.accounts().find("discord", discordId);
			if (account != null) {
				context.accounts().unlink(account.id(), "discord", discordId);
				System.out.printf("Unlinked Discord user %s from Baseline account %s after guild departure%n",
						discordId, account.id());
			}
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not unlink departing Discord user " + discordId + ": " + e.getMessage());
		}
	}

	private void synchronizeNewDiscordRoles(String discordId, List<Role> addedRoles) {
		try {
			AccountStore.LinkedAccount account = context.accounts().find("discord", discordId);
			if (account == null) {
				return;
			}
			Set<String> addedRoleIds = addedRoles.stream()
					.map(Role::getId)
					.collect(java.util.stream.Collectors.toSet());
			for (Map.Entry<String, String> mapping : context.accounts().discordRoleMappings().entrySet()) {
				if (!addedRoleIds.contains(mapping.getValue())) {
					continue;
				}
				BaselineRoleReference baselineRole;
				try {
					baselineRole = BaselineRoleReference.parse(mapping.getKey());
				} catch (IllegalArgumentException e) {
					context.warnings().warn("Ignoring invalid Baseline role mapping key: " + mapping.getKey());
					continue;
				}
				if (context.accounts().grantRoleIfAbsent(
						account.id(), baselineRole.serverId(), baselineRole.roleId())) {
					System.out.printf("Granted Baseline role %s to account %s from Discord role %s%n",
							mapping.getKey(), account.id(), mapping.getValue());
				}
			}
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not synchronize Discord role grants for user "
					+ discordId + ": " + e.getMessage());
		}
	}

	private void reconcile() {
		try {
			for (AccountStore.LinkedAccount account : context.accounts().list()) {
				synchronize(account);
			}
		} catch (SQLException e) {
			context.warnings().warn("Could not reconcile Discord account roles and nicknames: " + e.getMessage());
		}
	}

	private void synchronize(AccountStore.LinkedAccount account) {
		AccountStore.Identity discordIdentity = account.identities().stream()
				.filter(identity -> identity.platform().equals("discord"))
				.findFirst().orElse(null);
		if (discordIdentity == null) {
			return;
		}
		context.guild().retrieveMemberById(discordIdentity.externalId()).queue(
				member -> synchronizeMember(account, member),
				failure -> context.warnings().warnDiscordFailure(
						"find linked Discord member " + discordIdentity.externalId(), failure));
	}

	private void synchronizeMember(AccountStore.LinkedAccount account, Member member) {
		Map<String, String> mappings;
		try {
			mappings = context.accounts().discordRoleMappings();
		} catch (SQLException e) {
			context.warnings().warn("Could not load Discord role mappings: " + e.getMessage());
			return;
		}
		Set<String> desiredRoleIds = account.roles().stream()
				.map(role -> mappings.get(BaselineRoleReference.format(role.serverId(), role.roleId())))
				.filter(Objects::nonNull)
				.collect(java.util.stream.Collectors.toSet());
		Set<String> managedRoleIds = Set.copyOf(mappings.values());
		var add = new ArrayList<Role>();
		var remove = new ArrayList<Role>();
		for (String roleId : managedRoleIds) {
			Role role = context.guild().getRoleById(roleId);
			if (role == null) {
				context.warnings().warn("Mapped Discord role " + roleId + " no longer exists");
				continue;
			}
			boolean hasRole = member.getRoles().stream().anyMatch(existing -> existing.getId().equals(roleId));
			if (desiredRoleIds.contains(roleId) && !hasRole) {
				if (!context.guild().getSelfMember().canInteract(role)) {
					context.warnings().warn("Cannot assign Discord role " + role.getName()
							+ ": move the bot's role above it");
				} else {
					add.add(role);
				}
			} else if (!desiredRoleIds.contains(roleId) && hasRole) {
				if (!context.guild().getSelfMember().canInteract(role)) {
					context.warnings().warn("Cannot remove Discord role " + role.getName()
							+ ": move the bot's role above it");
				} else {
					remove.add(role);
				}
			}
		}
		if (!add.isEmpty() || !remove.isEmpty()) {
			context.guild().modifyMemberRoles(member, add, remove).queue(
					ignored -> { },
					failure -> context.warnings().warnDiscordFailure(
							"synchronize roles for " + member.getId(), failure));
		}
		if (!Objects.equals(member.getNickname(), account.nickname())) {
			context.guild().modifyNickname(member, account.nickname()).queue(
					ignored -> { },
					failure -> context.warnings().warnDiscordFailure(
							"synchronize nickname for " + member.getId(), failure));
		}
	}

	private void warnMappedPermissions() {
		if (context.configuration().logChannelId() != null) {
			var logChannel = context.guild().getTextChannelById(context.configuration().logChannelId());
			if (logChannel == null) {
				context.warnings().warn("Configured DISCORD_LOG_CHANNEL_ID is missing or is not a text channel.");
			} else {
				context.warnings().checkLogChannel(logChannel);
			}
		}
		try {
			for (var mapping : context.accounts().discordChannelMappings().values()) {
				var channel = context.guild().getTextChannelById(mapping.channelId());
				if (channel == null) {
					context.warnings().warn(
							"Mapped Discord text channel " + mapping.channelId() + " no longer exists.");
				} else {
					context.warnings().checkChannel(channel);
				}
			}
			for (String roleId : context.accounts().discordRoleMappings().values()) {
				Role role = context.guild().getRoleById(roleId);
				if (role == null) {
					context.warnings().warn("Mapped Discord role " + roleId + " no longer exists.");
				} else {
					context.warnings().checkRole(role);
				}
			}
		} catch (SQLException e) {
			context.warnings().warn("Could not inspect Discord mappings for permissions: " + e.getMessage());
		}
	}

	@Override
	public void close() {
		if (reconciler != null) {
			reconciler.shutdownNow();
		}
	}
}
