package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;

import java.util.Optional;

final class XaeroWaypointMessage {
	private static final int PART_COUNT = 9;
	private static final int MAX_EMBED_TITLE_LENGTH = 256;
	private static final int MAX_EMBED_FIELD_VALUE_LENGTH = 1024;
	private static final int MAX_EMBED_FOOTER_TEXT_LENGTH = 2048;
	private static final String WAYPOINT_SET_LABEL = "Waypoint set: ";

	private final String name;
	private final String marker;
	private final int x;
	private final int y;
	private final int z;
	private final String waypointSet;

	private XaeroWaypointMessage(String name, String marker, int x, int y, int z, String waypointSet) {
		this.name = name;
		this.marker = marker;
		this.x = x;
		this.y = y;
		this.z = z;
		this.waypointSet = waypointSet;
	}

	static Optional<XaeroWaypointMessage> parse(String message) {
		if (message == null) {
			return Optional.empty();
		}
		String[] parts = message.split(":", -1);
		if (parts.length != PART_COUNT || !parts[0].equals("xaero-waypoint")
				|| parts[1].isBlank() || parts[1].length() > MAX_EMBED_TITLE_LENGTH
				|| parts[2].isBlank() || parts[2].length() > MAX_EMBED_FIELD_VALUE_LENGTH
				|| parts[8].isBlank()
				|| parts[8].length() > MAX_EMBED_FOOTER_TEXT_LENGTH - WAYPOINT_SET_LABEL.length()
				|| (!parts[6].equals("true") && !parts[6].equals("false"))) {
			return Optional.empty();
		}
		try {
			Integer.parseInt(parts[7]);
			return Optional.of(new XaeroWaypointMessage(
					parts[1], parts[2], Integer.parseInt(parts[3]), Integer.parseInt(parts[4]),
					Integer.parseInt(parts[5]), parts[8]));
		} catch (NumberFormatException exception) {
			return Optional.empty();
		}
	}

	MessageEmbed toEmbed() {
		return new EmbedBuilder()
				.setTitle(name)
				.setDescription("**Coordinates**\n`X: " + x + ", Y: " + y + ", Z: " + z + "`")
				.addField("Marker", marker, true)
				.setFooter(WAYPOINT_SET_LABEL + waypointSet)
				.build();
	}
}