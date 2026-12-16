package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ImagePreviewTest {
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

	private ImagePreview preview(String url) {
		return new ImagePreview(url, new ImageData(1, 1, new byte[0]));
	}
}