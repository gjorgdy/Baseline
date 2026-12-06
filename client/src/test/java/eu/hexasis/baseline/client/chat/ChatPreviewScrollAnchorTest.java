package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatPreviewScrollAnchorTest {
	@Test
	@Tag("TestID=VCS-UT-CSA-001")
	void keepsTheFirstVisibleMessageInPlaceWhenRowsAreAddedBeforeIt() {
		ChatPreviewScrollAnchor<String> anchor = ChatPreviewScrollAnchor.capture(
				List.of("newest", "visible", "older"), 1);

		int restoredPosition = anchor.findPosition(
				List.of("newest", "newest", "visible", "older"), 3);

		assertEquals(2, restoredPosition);
	}

	@Test
	@Tag("TestID=VCS-UT-CSA-002")
	void preservesTheVisibleRowWithinTheAnchoredMessage() {
		ChatPreviewScrollAnchor<String> anchor = ChatPreviewScrollAnchor.capture(
				List.of("newest", "visible", "visible", "older"), 2);

		int restoredPosition = anchor.findPosition(
				List.of("newest", "newest", "visible", "visible", "visible", "older"), 4);

		assertEquals(3, restoredPosition);
	}
}