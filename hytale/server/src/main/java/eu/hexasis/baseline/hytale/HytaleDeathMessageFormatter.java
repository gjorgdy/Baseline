package eu.hexasis.baseline.hytale;

import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class HytaleDeathMessageFormatter {
	private static final Map<String, String> WORD_REPLACEMENTS = Map.ofEntries(
			Map.entry("your", "their"),
			Map.entry("yours", "theirs"),
			Map.entry("yourself", "themselves"),
			Map.entry("yourselves", "themselves"),
			Map.entry("were", "was"),
			Map.entry("weren't", "wasn't"),
			Map.entry("aren't", "isn't"),
			Map.entry("haven't", "hasn't"),
			Map.entry("don't", "doesn't"),
			Map.entry("are", "is"),
			Map.entry("have", "has"),
			Map.entry("do", "does"));
	private static final Map<String, String> PLAYER_CONTRACTIONS = Map.ofEntries(
			Map.entry("you're", "is"),
			Map.entry("you’re", "is"),
			Map.entry("you've", "has"),
			Map.entry("you’ve", "has"),
			Map.entry("you'll", "will"),
			Map.entry("you’ll", "will"),
			Map.entry("you'd", "would"),
			Map.entry("you’d", "would"));
	private static final Pattern PRECEDING_MODAL_OR_INFINITIVE = Pattern.compile(
			"(?i)\\b(?:can|could|may|might|must|shall|should|will|would|to|you'd|you’d|you'll|you’ll)"
					+ "(?:\\s+[\\p{L}\\p{N}_]+){0,3}\\s*$");
	private static final Pattern REPLACEMENT_PATTERN = Pattern.compile(
			"(?<![\\p{L}\\p{N}_])(?:"
					+ Stream.concat(WORD_REPLACEMENTS.keySet().stream(),
							PLAYER_CONTRACTIONS.keySet().stream())
						.sorted(Comparator.comparingInt(String::length).reversed())
						.map(Pattern::quote)
						.collect(Collectors.joining("|"))
					+ "|you)(?![\\p{L}\\p{N}_])",
				Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	private HytaleDeathMessageFormatter() {
	}

	static String format(String playerName, String deathMessage) {
		Matcher matcher = REPLACEMENT_PATTERN.matcher(deathMessage);
		StringBuffer formattedMessage = new StringBuffer();
		while (matcher.find()) {
			String replacement = replacementFor(matcher.group(), playerName, deathMessage, matcher.start());
			matcher.appendReplacement(formattedMessage, Matcher.quoteReplacement(replacement));
		}
		matcher.appendTail(formattedMessage);
		return formattedMessage.toString();
	}

	private static String replacementFor(
			String matchedText, String playerName, String deathMessage, int matchStart) {
		String normalizedText = matchedText.toLowerCase(Locale.ROOT);
		if (normalizedText.equals("you")) {
			return playerName;
		}

		String contractionVerb = PLAYER_CONTRACTIONS.get(normalizedText);
		if (contractionVerb != null) {
			return playerName + " " + contractionVerb;
		}

		if ((normalizedText.equals("have") || normalizedText.equals("do"))
				&& PRECEDING_MODAL_OR_INFINITIVE.matcher(deathMessage.substring(0, matchStart)).find()) {
			return matchedText;
		}

		String replacement = WORD_REPLACEMENTS.get(normalizedText);
		return preserveCapitalization(matchedText, replacement);
	}

	private static String preserveCapitalization(String matchedText, String replacement) {
		if (matchedText.equals(matchedText.toUpperCase(Locale.ROOT))) {
			return replacement.toUpperCase(Locale.ROOT);
		}
		if (Character.isUpperCase(matchedText.charAt(0))) {
			return Character.toUpperCase(replacement.charAt(0)) + replacement.substring(1);
		}
		return replacement;
	}
}