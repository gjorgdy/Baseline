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
				"xaero-waypoint:Home:H:-42:72:105:false:0:Internal-overworld-waypoints");

		assertTrue(waypoint.isPresent());
		var embed = waypoint.orElseThrow().toEmbed();
		assertEquals("Home", embed.getTitle());
		assertEquals("**Coordinates**\n`X: -42, Y: 72, Z: 105`", embed.getDescription());
		assertEquals("Marker", embed.getFields().get(0).getName());
		assertEquals("H", embed.getFields().get(0).getValue());
		assertEquals("Waypoint set: Internal-overworld-waypoints", embed.getFooter().getText());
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