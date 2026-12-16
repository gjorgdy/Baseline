package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class XaeroWaypointMessageTest {
	@Test
	@Tag("TestID=VCS-UT-DIS-026")
	void convertsXaeroWaypointMessageIntoEmbed() {
		var waypoint = XaeroWaypointMessage.parse(
				"xaero-waypoint:gui.xaero-deathpoint:H:-42:72:105:false:0:Internal-overworld-waypoints");

		assertTrue(waypoint.isPresent());
		var embed = waypoint.orElseThrow().toEmbed();
		assertEquals("H : Death", embed.getAuthor().getName());
		assertEquals("-42, 72, 105 in Overworld", embed.getDescription());
		assertEquals("Xaero Waypoint", embed.getFooter().getText());
		assertEquals(0xACACAC, embed.getColorRaw() & 0xFFFFFF);
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-028")
	void convertsExtendedXaeroWaypointFormatAndIgnoresMetadataFields() {
		var waypoint = XaeroWaypointMessage.parse(
				"xaero-waypoint:Hiero:H:61:83:-29:17:false:0:Internal-overworld");

		assertTrue(waypoint.isPresent());
		var embed = waypoint.orElseThrow().toEmbed();
		assertEquals("H : Hiero", embed.getAuthor().getName());
		assertEquals("61, 83, -29 in Overworld", embed.getDescription());
		assertEquals("Xaero Waypoint", embed.getFooter().getText());
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-029")
	void mapsKnownDimensionIdentifiersToReadableNames() {
		assertEquals("1, 2, 3 in Overworld", embedDescriptionForDimension("Internal-overworld-waypoints"));
		assertEquals("1, 2, 3 in Overworld", embedDescriptionForDimension("Internal-overworld"));
		assertEquals("1, 2, 3 in The Nether", embedDescriptionForDimension("Internal-The-Nether"));
	}

	private String embedDescriptionForDimension(String dimension) {
		return XaeroWaypointMessage.parse("xaero-waypoint:Home:H:1:2:3:false:0:" + dimension)
				.orElseThrow().toEmbed().getDescription();
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-027")
	void rejectsMalformedXaeroWaypointMessages() {
		assertFalse(XaeroWaypointMessage.parse(
				"xaero-waypoint:Home:H:not-a-coordinate:72:105:false:0:Internal-overworld-waypoints").isPresent());
		assertFalse(XaeroWaypointMessage.parse("xaero-waypoint:Home:H:-42:72:105").isPresent());
		assertFalse(XaeroWaypointMessage.parse("ordinary chat message").isPresent());
	}
}