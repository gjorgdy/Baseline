package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.client.mention.MentionDirectory;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineMentionTags;
import eu.hexasis.baseline.protocol.BaselineUser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MarkdownParser {
	private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})[ \\t]+");
	private static final Pattern QUOTE = Pattern.compile("^ {0,3}(>+)[ \\t]?");
	private static final Pattern MULTILINE_QUOTE = Pattern.compile("^ {0,3}>>>[ \\t]?");
	private static final Pattern LIST = Pattern.compile("^( *)([-+*]|\\d+[.)])[ \\t]+");
	private static final Pattern SUBTEXT = Pattern.compile("^ {0,3}-#[ \\t]+");
	private static final Pattern MASKED_LINK =
			Pattern.compile("\\[((?:\\[[^]\\n]+]|[^]\\[\\n])+)]\\(<?(https?://[^\\s)>]+)>?\\)");
	private static final int BOLD = 1;
	private static final int ITALIC = 1 << 1;
	private static final int UNDERLINE = 1 << 2;
	private static final int STRIKETHROUGH = 1 << 3;
	private MarkdownParser() {
	}

	public static List<Segment> parse(String text) {
		List<Segment> result = new ArrayList<>();
		String[] lines = BaselineProtocol.normalizeEscapedNewlines(text).split("\\n", -1);
		boolean inCodeBlock = false;
		boolean inMultilineQuote = false;
		boolean renderedLine = false;
		for (String current : lines) {
			if (current.stripLeading().startsWith("```")) {
				inCodeBlock = !inCodeBlock;
				continue;
			}
			Matcher multilineQuote = MULTILINE_QUOTE.matcher(current);
			if (!inCodeBlock && multilineQuote.find()) {
				inMultilineQuote = true;
			}
			if (renderedLine) {
				add(result, "\n", 0, null, null, false);
			}
			if (inCodeBlock) {
				add(result, current, 0, 0xAAAAAA, null, false);
			} else {
				parseLine(current, inMultilineQuote, result);
			}
			renderedLine = true;
		}
		return List.copyOf(result);
	}

	private static void parseLine(String text, boolean inMultilineQuote, List<Segment> result) {
		int start = 0;
		int flags = 0;
		Integer color = null;
		Matcher heading = HEADING.matcher(text);
		Matcher quote = QUOTE.matcher(text);
		Matcher list = LIST.matcher(text);
		Matcher subtext = SUBTEXT.matcher(text);
		boolean explicitQuote = quote.find();
		if (heading.find()) {
			start = heading.end();
			flags |= BOLD;
			color = 0xFFFF55;
		} else if (explicitQuote || inMultilineQuote) {
			if (explicitQuote) {
				start = quote.end();
			}
			add(result, "│ ", 0, 0xAAAAAA, null, false);
			flags |= ITALIC;
			color = 0xAAAAAA;
		} else if (list.find()) {
			start = list.end();
			String marker = list.group(2);
			add(result, "  ".repeat(list.group(1).length() / 2)
							+ (marker.matches("\\d+[.)]") ? marker + " " : "• "),
					0, 0xAAAAAA, null, false);
		} else if (subtext.find()) {
			start = subtext.end();
			flags |= ITALIC;
			color = 0xAAAAAA;
		}
		parseInline(text, start, text.length(), flags, color, false, result);
	}

	private static void parseInline(
			String text, int start, int end, int flags, Integer color, boolean spoiler, List<Segment> result) {
		Map<Integer, LinkParser.Link> links = new HashMap<>();
		for (LinkParser.Link link : LinkParser.findLinks(text.substring(start, end))) {
			links.put(start + link.start(), new LinkParser.Link(
					start + link.start(), start + link.end(), link.target()));
		}

		StringBuilder plain = new StringBuilder();
		int index = start;
		while (index < end) {
			if (text.charAt(index) == '\\' && index + 1 < end) {
				plain.append(text.charAt(index + 1));
				index += 2;
				continue;
			}
			if (text.charAt(index) == '`') {
				int ticks = text.startsWith("```", index) ? 3 : 1;
				int close = text.indexOf("`".repeat(ticks), index + ticks);
				if (close >= 0 && close < end) {
					flush(result, plain, flags, color, spoiler);
					int contentStart = index + ticks;
					if (ticks == 3 && contentStart < close && text.charAt(contentStart) == '\n') {
						contentStart++;
					}
					String code = text.substring(contentStart, close);
					add(result, code, 0, 0xAAAAAA, null, false);
					index = close + ticks;
					continue;
				}
			}
			Matcher masked = MASKED_LINK.matcher(text);
			masked.region(index, end);
			if (masked.lookingAt() && LinkParser.findLinks(masked.group(2)).stream()
					.anyMatch(link -> link.start() == 0 && link.end() == masked.group(2).length())) {
				flush(result, plain, flags, color, spoiler);
				add(result, masked.group(1), flags | UNDERLINE, 0x55AAFF, masked.group(2), spoiler);
				index = masked.end();
				continue;
			}
			LinkParser.Link link = links.get(index);
			if (link != null) {
				flush(result, plain, flags, color, spoiler);
				add(result, text.substring(link.start(), link.end()), flags | UNDERLINE,
						0x55AAFF, link.target(), spoiler);
				index = link.end();
				continue;
			}
			if (text.charAt(index) == '@') {
				BaselineUser mentionedUser = BaselineMentionTags.findAt(text, index, MentionDirectory.users());
				if (mentionedUser != null) {
					flush(result, plain, flags, color, spoiler);
					String name = mentionedUser.displayName();
					add(result, text.substring(index, index + name.length() + 1), flags | UNDERLINE,
							0x55AAFF, null, spoiler, mentionedUser.id());
					index += name.length() + 1;
					continue;
				}
			}
			String delimiter = delimiterAt(text, index, end);
			if (delimiter != null) {
				int closing = findClosing(text, delimiter, index + delimiter.length(), end);
				if (closing > index + delimiter.length()) {
					flush(result, plain, flags, color, spoiler);
					int nextFlags = flags;
					boolean nextSpoiler = spoiler;
					if (delimiter.equals("||")) {
						nextSpoiler = !spoiler;
					} else {
						int flag = switch (delimiter) {
							case "**" -> BOLD;
							case "__" -> UNDERLINE;
							case "*", "_" -> ITALIC;
							case "~~" -> STRIKETHROUGH;
							default -> 0;
						};
						nextFlags ^= flag;
					}
					parseInline(text, index + delimiter.length(), closing, nextFlags,
							color, nextSpoiler, result);
					index = closing + delimiter.length();
					continue;
				}
			}
			plain.append(text.charAt(index++));
		}
		flush(result, plain, flags, color, spoiler);
	}

	private static String delimiterAt(String text, int index, int end) {
		for (String delimiter : List.of("||", "~~", "**", "__", "*", "_")) {
			if (index + delimiter.length() <= end && text.startsWith(delimiter, index)
					&& index + delimiter.length() < end
					&& (delimiter.charAt(0) != '_' || index == 0
							|| !Character.isLetterOrDigit(text.charAt(index - 1)))) {
				return delimiter;
			}
		}
		return null;
	}

	private static int findClosing(String text, String delimiter, int from, int end) {
		for (int index = from; index + delimiter.length() <= end; index++) {
			if (text.charAt(index) == '\\') {
				index++;
			} else if (text.startsWith(delimiter, index)
					&& (delimiter.charAt(0) != '_' || index + delimiter.length() == end
							|| !Character.isLetterOrDigit(text.charAt(index + delimiter.length())))) {
				return index;
			}
		}
		return -1;
	}

	private static void flush(List<Segment> result, StringBuilder text, int flags, Integer color, boolean spoiler) {
		if (!text.isEmpty()) {
			add(result, text.toString(), flags, color, null, spoiler);
			text.setLength(0);
		}
	}

	private static void add(
			List<Segment> result, String text, int flags, Integer color, String link, boolean spoiler) {
		add(result, text, flags, color, link, spoiler, null);
	}

	private static void add(
			List<Segment> result, String text, int flags, Integer color, String link,
			boolean spoiler, UUID mentionAccountId) {
		if (text.isEmpty()) {
			return;
		}
		if (!result.isEmpty()) {
			Segment previous = result.get(result.size() - 1);
			if (previous.flags() == flags && java.util.Objects.equals(previous.color(), color)
					&& java.util.Objects.equals(previous.link(), link) && previous.spoiler() == spoiler
					&& java.util.Objects.equals(previous.mentionAccountId(), mentionAccountId)) {
				result.set(result.size() - 1, new Segment(
						previous.text() + text, flags, color, link, spoiler, mentionAccountId));
				return;
			}
		}
		result.add(new Segment(text, flags, color, link, spoiler, mentionAccountId));
	}

	public record Segment(String text, int flags, Integer color, String link, boolean spoiler, UUID mentionAccountId) {
		public Segment(String text, int flags, Integer color, String link, boolean spoiler) {
			this(text, flags, color, link, spoiler, null);
		}
		public boolean bold() {
			return (flags & BOLD) != 0;
		}

		public boolean italic() {
			return (flags & ITALIC) != 0;
		}

		public boolean underlined() {
			return (flags & UNDERLINE) != 0;
		}

		public boolean strikethrough() {
			return (flags & STRIKETHROUGH) != 0;
		}
	}
}
