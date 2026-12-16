package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaPreviewSlotTest {
	@Test
	@Tag("TestID=VCS-UT-MVW-009")
	void retainsTheUrlWhileMediaIsLoading() {
		String url = "https://example.com/image.png";

		MediaPreviewSlot slot = MediaPreviewSlot.loading(url);

		assertEquals(url, slot.url());
		assertNull(slot.preview());
		assertTrue(slot.loading());
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-010")
	void associatesLoadedMediaWithItsSourceUrl() {
		ImagePreview preview = new ImagePreview("https://example.com/image.png",
				new ImageData(1, 1, new byte[]{1}));

		MediaPreviewSlot slot = MediaPreviewSlot.loaded(preview);

		assertEquals(preview.url(), slot.url());
		assertSame(preview, slot.preview());
		assertFalse(slot.loading());
	}
}