package eu.hexasis.baseline.client.chat;

import com.vdurmont.emoji.Emoji;
import com.vdurmont.emoji.EmojiManager;
import eu.hexasis.baseline.protocol.UnicodeEmoji;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Tracks emoji shortcodes typed in one chat input and provides matching local suggestions. */
public final class EmojiCompletionState {
	public static final int MAX_SUGGESTION_COUNT = 20;
	private static final int MAX_ALIAS_LENGTH = 64;
	private static final List<EmojiCompletion> ALL_EMOJIS = loadEmojis();
	private static final Map<String, EmojiCompletion> EMOJIS_BY_ALIAS = indexEmojis(ALL_EMOJIS);
	private static final Map<Integer, List<EmojiCompletion>> EMOJIS_BY_FIRST_CODEPOINT = indexUnicodeEmojis(ALL_EMOJIS);

	private int tokenStart = -1;
	private int tokenEnd = -1;
	private String tokenPrefix;
	private long emojiRegistryRevision = -1;
	private List<EmojiCompletion> suggestions = List.of();

	/** Updates the visible suggestions for the shortcode token at the supplied cursor position. */
	public void update(String text, int cursorPosition) {
		int[] bounds = activeTokenBounds(text, cursorPosition);
		if (bounds == null) {
			clear();
			return;
		}
		int aliasEnd = bounds[1];
		if (aliasEnd > bounds[0] + 1 && text.charAt(aliasEnd - 1) == ':') {
			aliasEnd--;
		}
		if (cursorPosition > aliasEnd) {
			clear();
			return;
		}
		String prefix = text.substring(bounds[0] + 1, cursorPosition);
		if (prefix.length() > MAX_ALIAS_LENGTH) {
			clear();
			return;
		}
		long currentRegistryRevision = DiscordGuildEmojiRegistry.revision();
		if (bounds[0] == tokenStart && bounds[1] == tokenEnd && prefix.equals(tokenPrefix)
				&& currentRegistryRevision == emojiRegistryRevision) {
			return;
		}
		tokenStart = bounds[0];
		tokenEnd = bounds[1];
		tokenPrefix = prefix;
		emojiRegistryRevision = currentRegistryRevision;
		String normalizedPrefix = prefix.toLowerCase(Locale.ROOT);
		Map<String, EmojiCompletion> candidates = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		DiscordGuildEmojiRegistry.completions().forEach(emoji -> candidates.putIfAbsent(emoji.alias(), emoji));
		ALL_EMOJIS.forEach(emoji -> candidates.putIfAbsent(emoji.alias(), emoji));
		suggestions = candidates.values().stream()
				.filter(emoji -> emoji.alias().toLowerCase(Locale.ROOT).startsWith(normalizedPrefix))
				.limit(MAX_SUGGESTION_COUNT)
				.toList();
		if (suggestions.isEmpty()) {
			clear();
		}
	}

	/** Clears the active token and its suggestions. */
	public void clear() {
		tokenStart = -1;
		tokenEnd = -1;
		tokenPrefix = null;
		emojiRegistryRevision = -1;
		suggestions = List.of();
	}

	/** Returns whether the current token has suggestions available. */
	public boolean isVisible() {
		return !suggestions.isEmpty() && tokenStart >= 0;
	}

	/** Returns the immutable emoji suggestions matching the active shortcode prefix. */
	public List<EmojiCompletion> suggestions() {
		return suggestions;
	}

	/** Returns the start offset of the active shortcode, or {@code -1} when none is active. */
	public int tokenStart() {
		return tokenStart;
	}

	/** Returns the end offset of the active shortcode, or {@code -1} when none is active. */
	public int tokenEnd() {
		return tokenEnd;
	}

	/** Replaces recognized shortcodes with their chat representation immediately before submission. */
	public String replaceShortcodesForSending(String text) {
		if (text == null || text.isEmpty()) {
			return text;
		}

		StringBuilder replaced = null;
		int copiedThrough = 0;
		for (int start = text.indexOf(':'); start >= 0; start = text.indexOf(':', start + 1)) {
			int end = text.indexOf(':', start + 1);
			if (end < 0) {
				break;
			}
			if (start > 0 && isAliasCharacter(text.charAt(start - 1))) {
				start = end;
				continue;
			}
			if (isMarkdownEmojiLink(text, start, end)) {
				start = end;
				continue;
			}
			String alias = text.substring(start + 1, end);
			if (!isValidAlias(alias)) {
				start = end;
				continue;
			}
			EmojiCompletion completion = completionForAlias(alias);
			if (completion == null) {
				start = end;
				continue;
			}
			if (replaced == null) {
				replaced = new StringBuilder(text.length());
			}
			replaced.append(text, copiedThrough, start).append(completion.replacementText());
			copiedThrough = end + 1;
			start = end;
		}
		return replaced == null ? text : replaced.append(text, copiedThrough, text.length()).toString();
	}

	private static EmojiCompletion completionForAlias(String alias) {
		EmojiCompletion completion = EMOJIS_BY_ALIAS.get(alias.toLowerCase(Locale.ROOT));
		var guildEmoji = DiscordGuildEmojiRegistry.findByName(alias);
		return guildEmoji == null
				? completion
				: new EmojiCompletion(guildEmoji.name(), null, guildEmoji.imageUrl());
	}

	private static boolean isMarkdownEmojiLink(String text, int start, int end) {
		return start > 0 && text.charAt(start - 1) == '[' && end + 2 < text.length()
				&& text.charAt(end + 1) == ']' && text.charAt(end + 2) == '(';
	}

	/** Returns the longest known Unicode emoji sequence beginning at the supplied UTF-16 offset. */
	public static EmojiCompletion matchUnicodeAt(String text, int start) {
		if (text == null || start < 0 || start >= text.length()) {
			return null;
		}
		List<EmojiCompletion> candidates = EMOJIS_BY_FIRST_CODEPOINT.get(text.codePointAt(start));
		if (candidates == null) {
			return null;
		}
		for (EmojiCompletion emoji : candidates) {
			if (text.startsWith(emoji.unicode(), start)) {
				return emoji;
			}
		}
		return null;
	}

	private static int[] activeTokenBounds(String text, int cursorPosition) {
		if (text == null || cursorPosition < 0 || cursorPosition > text.length()) {
			return null;
		}
		for (int start = text.lastIndexOf(':', cursorPosition - 1); start >= 0;
				start = text.lastIndexOf(':', start - 1)) {
			if (start > 0 && isAliasCharacter(text.charAt(start - 1))) {
				continue;
			}
			int end = start + 1;
			while (end < text.length() && isAliasCharacter(text.charAt(end))) {
				end++;
			}
			if (end < text.length() && text.charAt(end) == ':') {
				end++;
			}
			if (cursorPosition >= start + 1 && cursorPosition <= end) {
				return new int[]{start, end};
			}
		}
		return null;
	}

	private static List<EmojiCompletion> loadEmojis() {
		Map<String, EmojiCompletion> emojis = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (Emoji emoji : EmojiManager.getAll()) {
			String unicode = emoji.getUnicode();
			if (unicode == null || unicode.isEmpty()) {
				continue;
			}
			String imageUrl = UnicodeEmoji.imageUrl(unicode);
			for (String alias : emoji.getAliases()) {
				if (isValidAlias(alias)) {
					emojis.putIfAbsent(alias, new EmojiCompletion(alias, unicode, imageUrl));
				}
			}
		}
		return List.copyOf(emojis.values());
	}

	private static Map<String, EmojiCompletion> indexEmojis(List<EmojiCompletion> emojis) {
		Map<String, EmojiCompletion> indexed = new HashMap<>();
		for (EmojiCompletion emoji : emojis) {
			indexed.put(emoji.alias().toLowerCase(Locale.ROOT), emoji);
		}
		return Map.copyOf(indexed);
	}

	private static Map<Integer, List<EmojiCompletion>> indexUnicodeEmojis(List<EmojiCompletion> emojis) {
		Map<Integer, Map<String, EmojiCompletion>> grouped = new HashMap<>();
		for (EmojiCompletion emoji : emojis) {
			int firstCodePoint = emoji.unicode().codePointAt(0);
			grouped.computeIfAbsent(firstCodePoint, ignored -> new HashMap<>())
					.putIfAbsent(emoji.unicode(), emoji);
		}
		Map<Integer, List<EmojiCompletion>> indexed = new HashMap<>();
		grouped.forEach((codePoint, byUnicode) -> {
			List<EmojiCompletion> matches = new ArrayList<>(byUnicode.values());
			matches.sort(Comparator.comparingInt((EmojiCompletion emoji) -> emoji.unicode().length()).reversed());
			indexed.put(codePoint, List.copyOf(matches));
		});
		return Map.copyOf(indexed);
	}

	private static boolean isValidAlias(String alias) {
		if (alias == null || alias.isEmpty() || alias.length() > MAX_ALIAS_LENGTH) {
			return false;
		}
		for (int index = 0; index < alias.length(); index++) {
			if (!isAliasCharacter(alias.charAt(index))) {
				return false;
			}
		}
		return true;
	}

	private static boolean isAliasCharacter(char character) {
		return character >= 'A' && character <= 'Z'
				|| character >= 'a' && character <= 'z'
				|| character >= '0' && character <= '9'
				|| character == '_' || character == '+' || character == '-';
	}
}