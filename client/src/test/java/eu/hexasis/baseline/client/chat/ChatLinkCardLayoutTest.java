package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatLinkCardLayoutTest {
	@Test
	@Tag("TestID=VCS-UT-LCL-001")
	void preservesThumbnailAspectRatioWithinCardBounds() {
		ChatLinkPreview preview = new ChatLinkPreview(
				"THE DATA STREAM", "The Stupendium", "YouTube", "https://i.ytimg.com/vi/abc/hqdefault.jpg");

		ChatLinkCardLayout standardLayout = ChatLinkCardLayout.compute(
				preview, 480, 360, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		assertEquals(107, standardLayout.thumbnailWidth());
		assertEquals(80, standardLayout.thumbnailHeight());

		ChatLinkCardLayout wideLayout = ChatLinkCardLayout.compute(
				preview, 1000, 100, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		assertEquals(300, wideLayout.thumbnailWidth());
		assertEquals(30, wideLayout.thumbnailHeight());
	}

	@Test
	@Tag("TestID=VCS-UT-LCL-002")
	void cutsOffBoxRightAfterTextVerticallyAndHorizontally() {
		ChatLinkPreview preview = new ChatLinkPreview(
				"Short Title", "Author", "YouTube", "https://i.ytimg.com/vi/abc/hqdefault.jpg");

		ChatLinkCardLayout layout = ChatLinkCardLayout.compute(
				preview, 480, 360, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		ChatLinkCardTextLine lastLine = layout.textLines().getLast();
		assertEquals(3, layout.textLines().size());
		assertEquals(lastLine.yOffset() + 9 + layout.padding(), layout.height());
		assertEquals(layout.thumbnailWidth() + 2 * layout.padding(), layout.width());
		assertTrue(layout.reservedChatLines() * 9 >= layout.height() + 4);
	}

	@Test
	@Tag("TestID=VCS-UT-LCL-003")
	void fitsTextOnlyCardWithoutExtraThumbnailSpace() {
		ChatLinkPreview preview = new ChatLinkPreview(
				"Example", null, "example.com", null);

		ChatLinkCardLayout layout = ChatLinkCardLayout.compute(
				preview, 0, 0, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		assertEquals(0, layout.thumbnailWidth());
		assertEquals(0, layout.thumbnailHeight());
		assertEquals(2, layout.textLines().size());
		assertEquals("example.com".length() * 6 + 2 * layout.padding(), layout.width());
		assertEquals(layout.textLines().getLast().yOffset() + 9 + layout.padding(), layout.height());
	}

	@Test
	@Tag("TestID=VCS-UT-LCP-002")
	void laysOutLoadingPlaceholderAsACompactCard() {
		ChatLinkPreview preview = ChatLinkPreview.loading("https://example.com/article");

		ChatLinkCardLayout layout = ChatLinkCardLayout.compute(
				preview, 0, 0, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		assertEquals("Loading preview...", layout.textLines().getFirst().text());
		assertEquals(0xFFB7BBC4, layout.textLines().getFirst().color());
		assertTrue(layout.width() > 0);
		assertTrue(layout.height() > 0);
	}

	@Test
	@Tag("TestID=VCS-UT-MVW-008")
	void laysOutLoadingMediaPlaceholderWithItsUrlTarget() {
		String sourceUrl = "https://example.com/image.png";
		ChatLinkPreview preview = ChatLinkPreview.loadingMedia(sourceUrl);

		ChatLinkCardLayout layout = ChatLinkCardLayout.compute(
				preview, 0, 0, 240, 1.0, 9, 9,
				String::length, (text, maxWidth) -> text);

		assertEquals("Loading media...", layout.textLines().getFirst().text());
		assertEquals(sourceUrl, preview.sourceUrl());
		assertTrue(layout.width() > 0);
	}

	@Test
	@Tag("TestID=VCS-UT-LCL-004")
	void centersContentVerticallyWithinReservedLines() {
		int slotTop = 200 - (11 + 1) * 9; // rowTopLine=11, slotLines=12 -> slotTop=92, slotBottom=200 (108px)
		int centeredTop = ChatLinkCardLayout.centeredSlotTop(200, 11, 12, 0, 9, 1.0, 60);

		assertEquals(slotTop + 24, centeredTop);
	}

	@Test
	@Tag("TestID=VCS-UT-LCL-005")
	void computesMessageFadeAlphaAndAppliesToArgbColors() {
		assertEquals(1.0F, ChatLinkCardLayout.messageFadeAlpha(100, 50));
		assertEquals(0.25F, ChatLinkCardLayout.messageFadeAlpha(190, 0), 0.0001F);
		assertEquals(0.0F, ChatLinkCardLayout.messageFadeAlpha(200, 0));
		assertEquals(0x80FFFFFF, ChatLinkCardLayout.applyAlpha(0xFFFFFFFF, 0.5F));
		assertEquals(0, ChatLinkCardLayout.applyAlpha(0xFFFFFFFF, 0.0F));
	}
}
