package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatLinkPreviewsTest {
	@Test
	@Tag("TestID=VCS-UT-LCP-001")
	void createsLoadingPlaceholderThatRetainsItsSourceUrl() {
		String sourceUrl = "https://example.com/article";

		ChatLinkPreview preview = ChatLinkPreview.loading(sourceUrl);

		assertEquals("Loading preview...", preview.title());
		assertEquals(sourceUrl, preview.sourceUrl());
		assertTrue(preview.loading());
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-002")
	void parsesOpenGraphFieldsAndResolvesRelativeImages() {
		ChatLinkPreview preview = ChatLinkPreviews.parseHtml("""
				<html><head>
				<meta content="Example &amp; More" property="og:site_name">
				<meta property="og:title" content="A useful title">
				<meta name="description" content="Page description">
				<meta property="og:image" content="/images/preview.png?size=large">
				</head></html>
				""", URI.create("https://example.com/articles/one"));

		assertEquals("A useful title", preview.title());
		assertEquals("Page description", preview.description());
		assertEquals("Example & More", preview.siteName());
		assertEquals("https://example.com/images/preview.png?size=large", preview.imageUrl());
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-003")
	void rejectsNonHttpOpenGraphImageUrls() {
		ChatLinkPreview preview = ChatLinkPreviews.parseHtml("""
				<meta property="og:title" content="Example">
				<meta property="og:image" content="javascript:alert(1)">
				""", URI.create("https://example.com/page"));

		assertEquals("Example", preview.title());
		assertNull(preview.imageUrl());
	}
}
