package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AdvancementEventContentTest {
	@Test
	@Tag("TestID=VCS-UT-EVT-006")
	void parsesTitleAndDescriptionFromAnAdvancementEvent() {
		AdvancementEventContent content = AdvancementEventContent.parse("## Stone Age\nMine stone with your new pickaxe");

		assertEquals("Stone Age", content.title());
		assertEquals("Mine stone with your new pickaxe", content.description());
	}

	@Test
	@Tag("TestID=VCS-UT-EVT-007")
	void handlesLegacyTitlesAndMissingContent() {
		assertEquals(new AdvancementEventContent("Stone Age", ""), AdvancementEventContent.parse("Stone Age"));
		assertEquals(new AdvancementEventContent("", ""), AdvancementEventContent.parse(null));
	}
}