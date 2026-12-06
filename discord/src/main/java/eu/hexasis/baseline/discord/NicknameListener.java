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
				.onSuccess(members -> onComplete.accept(synchronizeMembers(members)))
				.onError(failure -> {
					context.warnings().warnDiscordFailure("load guild members for nickname sync", failure);
					onComplete.accept(false);
				});
	}

	private boolean synchronizeMembers(List<Member> members) {
		int updated = 0;
		boolean complete = true;
		for (Member member : members) {
			if (member.getUser().isBot()) {
				continue;
			}
			String nickname = member.getNickname() == null
					? member.getUser().getEffectiveName()
					: member.getNickname();
			try {
				if (context.accounts().updateDiscordNickname(member.getId(), nickname)) {
					updated++;
				}
			} catch (SQLException | IllegalArgumentException e) {
				complete = false;
				context.warnings().warn("Could not sync Discord nickname for "
						+ member.getId() + ": " + e.getMessage());
			}
		}
		System.out.printf("Checked %d Discord guild members; synchronized %d linked account nicknames%n",
				members.size(), updated);
		return complete;
	}

	@Override
	public void onGuildMemberUpdateNickname(GuildMemberUpdateNicknameEvent event) {
		if (!event.getGuild().getId().equals(context.configuration().guildId())
				|| event.getUser().isBot()
				|| java.util.Objects.equals(event.getOldNickname(), event.getNewNickname())) {
			return;
		}
		try {
			String nickname = event.getNewNickname() == null
					? event.getUser().getEffectiveName()
					: event.getNewNickname();
			if (context.accounts().updateDiscordNickname(event.getUser().getId(), nickname)) {
				System.out.printf("Updated Baseline nickname from Discord for user %s%n", event.getUser().getId());
			}
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not save Discord nickname for "
					+ event.getUser().getId() + ": " + e.getMessage());
		}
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
		try {
			Member member = context.guild().getMemberById(user.getId());
			String nickname = member != null && member.getNickname() != null
					? member.getNickname() : user.getEffectiveName();
			if (context.accounts().updateDiscordNickname(user.getId(), nickname)) {
				System.out.printf("Updated Baseline nickname from Discord for user %s%n", user.getId());
			}
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not save Discord display name for " + user.getId() + ": " + e.getMessage());
		}
	}
}
