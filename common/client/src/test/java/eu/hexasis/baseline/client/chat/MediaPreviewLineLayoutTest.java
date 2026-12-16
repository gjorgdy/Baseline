package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaPreviewLineLayoutTest {
	@Test
	@Tag("TestID=VCS-UT-MVW-018")
	void appendsPreviewRowsToRebuiltChatLines() {
		List<String> freshlyWrappedMessage = List.of("Shared an image: [image.png]");
		List<String> refreshedLayout = MediaPreviewLineLayout.appendReservedRows(freshlyWrappedMessage, "", 12);

		assertEquals("Shared an image: [image.png]", refreshedLayout.getFirst());
		assertTrue(refreshedLayout.subList(1, refreshedLayout.size()).stream().allMatch(String::isEmpty));
		assertEquals(13, refreshedLayout.size());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-019")
	void rejectsNegativeReservedRowCounts() {
		assertThrows(IllegalArgumentException.class,
				() -> MediaPreviewLineLayout.appendReservedRows(List.of("message"), "", -1));
	}
}