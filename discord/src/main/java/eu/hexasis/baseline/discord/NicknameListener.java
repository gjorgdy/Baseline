package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateNicknameEvent;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.user.update.UserUpdateGlobalNameEvent;
import net.dv8tion.jda.api.events.user.update.UserUpdateNameEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;

final class NicknameListener extends ListenerAdapter {
	private final Context context;

	NicknameListener(Context context) {
		this.context = context;
	}

	void synchronizeGuildMembers(Consumer<Boolean> onComplete) {
		context.guild().loadMembers()
				.onSuccess(members -> context.eventTasks().execute(
						"synchronize nicknames for loaded guild members",
						() -> onComplete.accept(synchronizeMembers(members)),
						failure -> onComplete.accept(false)))
				.onError(failure -> {
					context.warnings().warnDiscordFailure("load guild members for nickname sync", failure);
					onComplete.accept(false);
				});
	}

	private boolean synchronizeMembers(List<Member> members) throws SQLException {
		boolean complete = true;
		for (Member member : members) {
			if (member.getUser().isBot()) {
				continue;
			}
			String nickname = member.getNickname() == null
					? member.getUser().getEffectiveName()
					: member.getNickname();
			try {
				context.accounts().updateDiscordNickname(member.getId(), nickname);
			} catch (IllegalArgumentException e) {
				complete = false;
				context.warnings().warn("Could not sync Discord nickname for "
						+ member.getId() + ": " + e.getMessage());
			}
		}
		return complete;
	}

	@Override
	public void onGuildMemberUpdateNickname(GuildMemberUpdateNicknameEvent event) {
		if (!event.getGuild().getId().equals(context.configuration().guildId())
				|| event.getUser().isBot()
				|| java.util.Objects.equals(event.getOldNickname(), event.getNewNickname())) {
			return;
		}
		String discordId = event.getUser().getId();
		context.eventTasks().execute("save Discord nickname for user " + discordId, () -> {
			String nickname = event.getNewNickname() == null
					? event.getUser().getEffectiveName()
					: event.getNewNickname();
			if (context.accounts().updateDiscordNickname(discordId, nickname)) {
				System.out.printf("Updated Baseline nickname from Discord for user %s%n", discordId);
			}
		});
	}

	@Override
	public void onUserUpdateName(UserUpdateNameEvent event) {
		synchronizeEffectiveName(event.getUser());
	}

	@Override
	public void onUserUpdateGlobalName(UserUpdateGlobalNameEvent event) {
		synchronizeEffectiveName(event.getUser());
	}

	private void synchronizeEffectiveName(User user) {
		if (user.isBot()) {
			return;
		}
		String discordId = user.getId();
		context.eventTasks().execute("save Discord display name for user " + discordId, () -> {
			Member member = context.guild().getMemberById(user.getId());
			String nickname = member != null && member.getNickname() != null
					? member.getNickname() : user.getEffectiveName();
			if (context.accounts().updateDiscordNickname(discordId, nickname)) {
				System.out.printf("Updated Baseline nickname from Discord for user %s%n", discordId);
			}
		});
	}
}
