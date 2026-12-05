package eu.hexasis.baseline.client.image;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class ScreenshotShareStateTest {
	@Test
	@Tag("TestID=VCS-UT-IMG-014")
	void resolvesOnlyRegisteredScreenshotsReferencedByChatMessages(@TempDir Path tempDir) throws IOException {
		Path screenshot = Files.createFile(tempDir.resolve("capture.png"));
		String token = ScreenshotShareState.registerShareableScreenshot(screenshot);

		assertEquals(token, ScreenshotShareState.screenshotTokenForMessage("Screenshot saved to capture.png"));
		assertEquals(token, ScreenshotShareState.screenshotTokenForMessage(
				"The view from spawn [Shared image: capture.png]"));
		assertNull(ScreenshotShareState.screenshotTokenForMessage("A different chat message"));
	}
}