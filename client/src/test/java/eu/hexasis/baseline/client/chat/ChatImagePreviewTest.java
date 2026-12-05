package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatImagePreviewTest {
	@Test
	@Tag("TestID=VCS-UT-VWR-001")
	void extractsFileNameWithoutQueryOrFragment() {
		assertEquals("photo.png", preview("https://example.com/media/photo.png?token=abc#preview").fileName());
	}

	@Test
	@Tag("TestID=VCS-UT-VWR-002")
	void usesFallbackWhenUrlHasNoFileName() {
		assertEquals("media", preview("https://example.com/media/").fileName());
	}

	private ChatImagePreview preview(String url) {
		return new ChatImagePreview(url, new ChatImageData(1, 1, new byte[0]));
	}
}