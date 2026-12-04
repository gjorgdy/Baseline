package eu.hexasis.baseline.client;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatImagePreviewsTest {
	@Test
	@Tag("TestID=VCS-UT-CLT-001")
	void onlyTreatsDirectMediaFileUrlsAsPreviewCandidates() {
		assertFalse(ChatImagePreviews.isPreviewMediaUrl("https://youtu.be/N9reZMAKMzA"));
		assertFalse(ChatImagePreviews.isPreviewMediaUrl("https://youtube.com/watch?v=N9reZMAKMzA"));
		assertTrue(ChatImagePreviews.isPreviewMediaUrl(
				"https://media.discordapp.net/attachments/1/2/caption.gif?ex=6b14229e&is=6b12d11e&hm=abc"));
		assertTrue(ChatImagePreviews.isPreviewMediaUrl(
				"https://images-ext-1.discordapp.net/external/hash/https/media.tenor.com/video.mp4"));
	}
}
