package eu.hexasis.baseline.client.mention;

import eu.hexasis.baseline.protocol.BaselineUser;

import java.util.List;
import java.util.Locale;

/** Provides autocomplete behavior for Baseline user tags in Minecraft chat. */
public final class MentionCompletion {
	private MentionCompletion() {
	}

	/** Returns linked users whose Baseline display names match the active {@code @} prefix. */
	public static List<BaselineUser> suggestions(String text, int cursor) {
		int mentionStart = activeMentionStart(text, cursor);
		if (mentionStart < 0) {
			return List.of();
		}
		String prefix = text.substring(mentionStart + 1, cursor).toLowerCase(Locale.ROOT);
		return MentionDirectory.users().stream()
				.filter(user -> user.displayName().toLowerCase(Locale.ROOT).startsWith(prefix))
				.toList();
	}

	/** Replaces the active {@code @} prefix with a selected user's Baseline display name. */
	public static String complete(String text, int cursor, BaselineUser user) {
		int mentionStart = activeMentionStart(text, cursor);
		if (mentionStart < 0 || !user.links().containsKey("discord")) {
			return text;
		}
		String suffix = text.substring(cursor);
		String separator = separatorAfterCompletion(suffix);
		return text.substring(0, mentionStart) + "@" + user.displayName() + separator + suffix;
	}

	/** Returns the cursor position immediately after a completed tag and its optional separator. */
	public static int cursorAfterCompletion(String text, int cursor, BaselineUser user) {
		int mentionStart = activeMentionStart(text, cursor);
		if (mentionStart < 0 || !user.links().containsKey("discord")) {
			return cursor;
		}
		String suffix = text.substring(cursor);
		int separatorLength = separatorAfterCompletion(suffix).length();
		return mentionStart + 1 + user.displayName().length() + separatorLength;
	}

	/** Returns the start of the active tag, or {@code -1} when the cursor is outside a tag. */
	public static int activeMentionStart(String text, int cursor) {
		if (text == null || cursor < 0 || cursor > text.length() || cursor == 0) {
			return -1;
		}
		int mentionStart = text.lastIndexOf('@', cursor - 1);
		if (mentionStart < 0 || (mentionStart > 0 && isNameCharacter(text.charAt(mentionStart - 1)))) {
			return -1;
		}
		for (int index = mentionStart + 1; index < cursor; index++) {
			char character = text.charAt(index);
			if (!isNameCharacter(character) && !Character.isWhitespace(character)) {
				return -1;
			}
		}
		return mentionStart;
	}

	private static boolean isNameCharacter(char character) {
		return Character.isLetterOrDigit(character) || character == '_';
	}

	private static String separatorAfterCompletion(String suffix) {
		return suffix.isEmpty() || !Character.isWhitespace(suffix.charAt(0)) ? " " : "";
	}
}