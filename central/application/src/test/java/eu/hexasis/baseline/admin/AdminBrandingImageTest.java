package eu.hexasis.baseline.admin;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class AdminBrandingImageTest {
	@Test
	@Tag("TestID=VCS-UT-ADM-001")
	void acceptsSameOriginAndHttpImageUrls() {
		assertEquals("./assets/favicon.png", AdminBrandingImage.normalizeUrl(null));
		assertEquals("/assets/brand.svg", AdminBrandingImage.normalizeUrl(" /assets/brand.svg "));
		assertEquals("https://images.example.test:8443/brand.png?rev=2",
				AdminBrandingImage.normalizeUrl("https://images.example.test:8443/brand.png?rev=2"));
		assertEquals("https://images.example.test:8443",
				AdminBrandingImage.contentSecurityPolicySource("https://images.example.test:8443/brand.png"));
	}

	@Test
	@Tag("TestID=VCS-UT-ADM-002")
	void rejectsUnsafeBrandingImageUrls() {
		assertThrows(IllegalArgumentException.class, () -> AdminBrandingImage.normalizeUrl("javascript:alert(1)"));
		assertThrows(IllegalArgumentException.class,
				() -> AdminBrandingImage.normalizeUrl("https://user:password@example.test/logo.png"));
		assertThrows(IllegalArgumentException.class, () -> AdminBrandingImage.normalizeUrl("/assets/../secret.png"));
	}
}