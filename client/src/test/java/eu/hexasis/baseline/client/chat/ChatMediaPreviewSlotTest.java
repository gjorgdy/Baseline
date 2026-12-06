package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatMediaPreviewSlotTest {
	@Test
	@Tag("TestID=VCS-UT-MVW-009")
	void retainsTheUrlWhileMediaIsLoading() {
		String url = "https://example.com/image.png";

		ChatMediaPreviewSlot slot = ChatMediaPreviewSlot.loading(url);

		assertEquals(url, slot.url());
		assertNull(slot.preview());
		assertTrue(slot.loading());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-010")
	void associatesLoadedMediaWithItsSourceUrl() {
		ChatImagePreview preview = new ChatImagePreview("https://example.com/image.png",
				new ChatImageData(1, 1, new byte[]{1}));

		ChatMediaPreviewSlot slot = ChatMediaPreviewSlot.loaded(preview);

		assertEquals(preview.url(), slot.url());
		assertSame(preview, slot.preview());
		assertFalse(slot.loading());
	}
}