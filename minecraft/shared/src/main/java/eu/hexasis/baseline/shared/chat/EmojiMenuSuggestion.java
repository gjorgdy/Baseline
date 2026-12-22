package eu.hexasis.baseline.shared.chat;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import eu.hexasis.baseline.client.chat.EmojiCompletion;

/** Displays an emoji beside its shortcode while applying only the Unicode value to the input. */
public final class EmojiMenuSuggestion extends Suggestion {
	private final String unicode;

	public EmojiMenuSuggestion(StringRange range, EmojiCompletion completion) {
		super(range, completion.shortcode());
		unicode = completion.unicode();
	}

	@Override
	public String getText() {
		return unicode + " " + super.getText();
	}

	@Override
	public String apply(String input) {
		StringRange range = getRange();
		StringBuilder result = new StringBuilder(input.length() + unicode.length() - range.getEnd() + range.getStart());
		result.append(input, 0, range.getStart());
		result.append(unicode);
		result.append(input, range.getEnd(), input.length());
		return result.toString();
	}
}