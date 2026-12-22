package eu.hexasis.baseline.shared.chat;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import eu.hexasis.baseline.client.chat.EmojiCompletion;

/** Displays an emoji beside its shortcode and applies the emoji's chat representation. */
public final class EmojiMenuSuggestion extends Suggestion {
	private final String replacement;
	private final String suggestionIcon;
	private final String imageUrl;

	public EmojiMenuSuggestion(StringRange range, EmojiCompletion completion) {
		super(range, completion.shortcode());
		replacement = completion.replacementText();
		suggestionIcon = completion.suggestionIcon();
		imageUrl = completion.imageUrl();
	}

	@Override
	public String getText() {
		return imageUrl != null ? "   " + super.getText() : suggestionIcon + " " + super.getText();
	}

	public String imageUrl() {
		return imageUrl;
	}

	@Override
	public String apply(String input) {
		StringRange range = getRange();
		StringBuilder result = new StringBuilder(input.length() + replacement.length() - range.getEnd() + range.getStart());
		result.append(input, 0, range.getStart());
		result.append(replacement);
		result.append(input, range.getEnd(), input.length());
		return result.toString();
	}
}