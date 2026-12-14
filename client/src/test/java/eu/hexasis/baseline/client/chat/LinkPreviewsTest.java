package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkPreviewsTest {
	@Test
	@Tag("TestID=VCS-UT-LCP-001")
	void createsLoadingPlaceholderThatRetainsItsSourceUrl() {
		String sourceUrl = "https://example.com/article";

		LinkPreview preview = LinkPreview.loading(sourceUrl);

		assertEquals("Loading preview...", preview.title());
		assertEquals(sourceUrl, preview.sourceUrl());
		assertTrue(preview.loading());
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-002")
	void parsesOpenGraphFieldsAndResolvesRelativeImages() {
		LinkPreview preview = LinkPreviews.parseHtml("""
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
		LinkPreview preview = LinkPreviews.parseHtml("""
				<meta property="og:title" content="Example">
				<meta property="og:image" content="javascript:alert(1)">
				""", URI.create("https://example.com/page"));

		assertEquals("Example", preview.title());
		assertNull(preview.imageUrl());
	}

	@Test
	@Tag("TestID=VCS-UT-CLT-005")
	void resolvesTenorAndGiphyOpenGraphThumbnails() {
		LinkPreview tenor = LinkPreviews.parseHtml("""
				<meta property="og:title" content="Tenor GIF">
				<meta property="og:image" content="https://media.tenor.com/abc123/tenor.gif">
				""", URI.create("https://tenor.com/view/funny-123"));
		LinkPreview giphy = LinkPreviews.parseHtml("""
				<meta property="og:title" content="Giphy GIF">
				<meta property="og:image:secure_url" content="https://media.giphy.com/media/abc123/giphy.gif">
				""", URI.create("https://giphy.com/gifs/funny-abc123"));

		assertEquals("https://media.tenor.com/abc123/tenor.gif", tenor.imageUrl());
		assertEquals("https://media.giphy.com/media/abc123/giphy.gif", giphy.imageUrl());
		assertTrue(ImagePreviews.isPreviewMediaUrl(tenor.imageUrl()));
		assertTrue(ImagePreviews.isPreviewMediaUrl(giphy.imageUrl()));
	}
}
