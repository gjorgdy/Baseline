package eu.hexasis.baseline.protocol;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Matches and replaces readable Baseline user tags in chat text. */
public final class BaselineMentionTags {
	private static final Pattern DISCORD_ID_PATTERN = Pattern.compile("[0-9]{1,24}");
	private BaselineMentionTags() {
	}

	/** Finds the longest linked-user tag beginning at the supplied {@code @} character. */
	public static BaselineUser findAt(String text, int start, Collection<BaselineUser> users) {
		Objects.requireNonNull(text);
		Objects.requireNonNull(users);
		if (start < 0 || start >= text.length() || text.charAt(start) != '@'
				|| (start > 0 && isNameCharacter(text.charAt(start - 1)))) {
			return null;
		}
		return findAtSorted(text, start, sortedUsers(users));
	}

	/** Finds each complete linked-user tag in chat text, preserving repeated occurrences. */
	public static List<BaselineUser> findMentions(String text, Collection<BaselineUser> users) {
		Objects.requireNonNull(text);
		Objects.requireNonNull(users);
		List<BaselineUser> sortedUsers = sortedUsers(users);
		List<BaselineUser> mentions = new ArrayList<>();
		for (int index = 0; index < text.length();) {
			BaselineUser user = text.charAt(index) == '@' ? findAtSorted(text, index, sortedUsers) : null;
			if (user == null) {
				index++;
				continue;
			}
			mentions.add(user);
			index += user.displayName().length() + 1;
		}
		return List.copyOf(mentions);
	}

	/** Returns whether a linked Baseline user has a display name beginning with the supplied prefix. */
	public static boolean matchesPrefix(BaselineUser user, String prefix) {
		Objects.requireNonNull(user);
		if (prefix == null || !isDiscordLinked(user)) {
			return false;
		}
		String name = user.displayName();
		return !name.isBlank() && name.length() >= prefix.length()
				&& name.regionMatches(true, 0, prefix, 0, prefix.length());
	}

	private static BaselineUser findAtSorted(String text, int start, List<BaselineUser> users) {
		if (start < 0 || start >= text.length() || text.charAt(start) != '@'
				|| (start > 0 && isNameCharacter(text.charAt(start - 1)))) {
			return null;
		}
		for (BaselineUser user : users) {
			String name = user.displayName();
			int end = start + 1 + name.length();
			if (name.isBlank() || !isDiscordLinked(user)
					|| end > text.length() || !text.regionMatches(true, start + 1, name, 0, name.length())
					|| (end < text.length() && isNameCharacter(text.charAt(end)))) {
				continue;
			}
			return user;
		}
		return null;
	}

	/** Replaces complete tags for linked users and preserves all other text. */
	public static String replaceTags(
			String text, Collection<BaselineUser> users, Function<BaselineUser, String> replacement) {
		Objects.requireNonNull(text);
		Objects.requireNonNull(users);
		Objects.requireNonNull(replacement);
		List<BaselineUser> sortedUsers = sortedUsers(users);
		StringBuilder result = new StringBuilder(text.length());
		for (int index = 0; index < text.length();) {
			BaselineUser user = text.charAt(index) == '@' ? findAtSorted(text, index, sortedUsers) : null;
			if (user == null) {
				result.append(text.charAt(index++));
				continue;
			}
			String name = user.displayName();
			result.append(Objects.requireNonNull(replacement.apply(user)));
			index += name.length() + 1;
		}
		return result.toString();
	}

	private static List<BaselineUser> sortedUsers(Collection<BaselineUser> users) {
		List<BaselineUser> sortedUsers = new ArrayList<>(users);
		sortedUsers.sort(Comparator.comparingInt((BaselineUser user) -> user.displayName().length()).reversed());
		return sortedUsers;
	}

	/** Returns whether a character belongs to a mention name for token boundary checks. */
	public static boolean isNameCharacter(char character) {
		return Character.isLetterOrDigit(character) || character == '_';
	}

	private static boolean isDiscordLinked(BaselineUser user) {
		return DISCORD_ID_PATTERN.matcher(user.links().getOrDefault("discord", "")).matches();
	}
}