package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkCardLayoutTest {
	@Test
	@Tag("TestID=VCS-UT-LCL-001")
	void preservesThumbnailAspectRatioWithinCardBounds() {
		LinkPreview preview = new LinkPreview(
				"THE DATA STREAM", "The Stupendium", "YouTube", "https://i.ytimg.com/vi/abc/hqdefault.jpg");

		LinkCardLayout standardLayout = LinkCardLayout.compute(
				preview, 480, 360, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		assertEquals(107, standardLayout.thumbnailWidth());
		assertEquals(80, standardLayout.thumbnailHeight());

		LinkCardLayout wideLayout = LinkCardLayout.compute(
				preview, 1000, 100, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		assertEquals(300, wideLayout.thumbnailWidth());
		assertEquals(30, wideLayout.thumbnailHeight());
	}

	@Test
	@Tag("TestID=VCS-UT-LCL-002")
	void cutsOffBoxRightAfterTextVerticallyAndHorizontally() {
		LinkPreview preview = new LinkPreview(
				"Short Title", "Author", "YouTube", "https://i.ytimg.com/vi/abc/hqdefault.jpg");

		LinkCardLayout layout = LinkCardLayout.compute(
				preview, 480, 360, 312, 1.0, 9, 9,
				text -> text.length() * 6,
				(text, maxWidth) -> text);

		LinkCardTextLine lastLine = layout.textLines().getLast();
		assertEquals(3, layout.textLines().size());
		assertEquals(lastLine.yOffset() + 9 + layout.padding(), layout.height());
		assertEquals(layout.thumbnailWidth() + 2 * layout.padding(), layout.width());
		assertTrue(layout.reservedChatLines() * 9 >= layout.height() + 4);
	}

	@Test
	@Tag("TestID=VCS-UT-LCL-003")
	void fitsTextOnlyCardWithoutExtraThumbnailSpace() {
		LinkPreview preview = new LinkPreview(
				"Example", null, "example.com", null);

		LinkCardLayout layout = LinkCardLayout.compute(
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
		LinkPreview preview = LinkPreview.loading("https://example.com/article");

		LinkCardLayout layout = LinkCardLayout.compute(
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
		LinkPreview preview = LinkPreview.loadingMedia(sourceUrl);

		LinkCardLayout layout = LinkCardLayout.compute(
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
		int centeredTop = LinkCardLayout.centeredSlotTop(200, 11, 12, 0, 9, 1.0, 60);

		assertEquals(slotTop + 24, centeredTop);
	}

	@Test
	@Tag("TestID=VCS-UT-LCL-005")
	void computesMessageFadeAlphaAndAppliesToArgbColors() {
		assertEquals(1.0F, LinkCardLayout.messageFadeAlpha(100, 50));
		assertEquals(0.25F, LinkCardLayout.messageFadeAlpha(190, 0), 0.0001F);
		assertEquals(0.0F, LinkCardLayout.messageFadeAlpha(200, 0));
		assertEquals(0x80FFFFFF, LinkCardLayout.applyAlpha(0xFFFFFFFF, 0.5F));
		assertEquals(0, LinkCardLayout.applyAlpha(0xFFFFFFFF, 0.0F));
	}
}
