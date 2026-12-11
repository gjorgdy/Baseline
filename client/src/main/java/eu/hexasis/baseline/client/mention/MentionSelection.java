package eu.hexasis.baseline.client.mention;

import eu.hexasis.baseline.protocol.BaselineUser;

import java.util.List;
import java.util.Objects;

/** Tracks the selected linked account while the Minecraft chat completion popup is open. */
public final class MentionSelection {
	private String activeQuery;
	private String dismissedQuery;
	private int selectedIndex;
	private List<BaselineUser> suggestions = List.of();

	/** Refreshes suggestions for the current text and cursor, resetting selection when the query changes. */
	public List<BaselineUser> update(String text, int cursor) {
		int mentionStart = MentionCompletion.activeMentionStart(text, cursor);
		String query = mentionStart < 0 ? null : text.substring(mentionStart, cursor);
		if (query != null && Objects.equals(dismissedQuery, query)) {
			suggestions = List.of();
			selectedIndex = 0;
			return suggestions;
		}
		dismissedQuery = null;
		if (query == null) {
			activeQuery = null;
			selectedIndex = 0;
			suggestions = List.of();
			return suggestions;
		}
		if (!Objects.equals(activeQuery, query)) {
			activeQuery = query;
			selectedIndex = 0;
		}
		suggestions = MentionCompletion.suggestions(text, cursor);
		if (suggestions.isEmpty()) {
			selectedIndex = 0;
		} else {
			selectedIndex = Math.floorMod(selectedIndex, suggestions.size());
		}
		return suggestions;
	}

	/** Hides the current suggestions until the active tag query changes. */
	public void dismiss(String text, int cursor) {
		int mentionStart = MentionCompletion.activeMentionStart(text, cursor);
		dismissedQuery = mentionStart < 0 ? null : text.substring(mentionStart, cursor);
		suggestions = List.of();
		selectedIndex = 0;
	}

	/** Moves the selection by the supplied number of rows, wrapping at either end. */
	public void move(int rows) {
		if (!suggestions.isEmpty()) {
			selectedIndex = Math.floorMod(selectedIndex + rows, suggestions.size());
		}
	}

	/** Returns the currently selected account, or {@code null} if no suggestions are visible. */
	public BaselineUser selected() {
		return suggestions.isEmpty() ? null : suggestions.get(selectedIndex);
	}

	/** Returns the current zero-based selection index. */
	public int selectedIndex() {
		return selectedIndex;
	}
}