package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;

import java.awt.Color;
import java.util.Locale;
import java.util.Optional;

final class XaeroWaypointMessage {
	private static final int LEGACY_PART_COUNT = 9;
	private static final int EXTENDED_PART_COUNT = 10;
	private static final int MAX_EMBED_AUTHOR_LENGTH = 256;
	private static final int MAX_DIMENSION_LENGTH = 2048;
	private static final String DEATHPOINT_TRANSLATION_KEY = "gui.xaero-deathpoint";
	private static final String FOOTER_TEXT = "Xaero Waypoint";
	private static final Color EMBED_COLOR = new Color(0xACACAC);

	private final String author;
	private final int x;
	private final int y;
	private final int z;
	private final String dimension;

	private XaeroWaypointMessage(String author, int x, int y, int z, String dimension) {
		this.author = author;
		this.x = x;
		this.y = y;
		this.z = z;
		this.dimension = dimension;
	}

	static Optional<XaeroWaypointMessage> parse(String message) {
		if (message == null) {
			return Optional.empty();
		}
		String[] parts = message.split(":", -1);
		if ((parts.length != LEGACY_PART_COUNT && parts.length != EXTENDED_PART_COUNT)
				|| !parts[0].equals("xaero-waypoint") || parts[1].isBlank() || parts[2].isBlank()) {
			return Optional.empty();
		}
		String author = parts[2] + " : " + displayName(parts[1]);
		String dimension = parts[parts.length - 1];
		if (author.length() > MAX_EMBED_AUTHOR_LENGTH || dimension.isBlank()
				|| dimension.length() > MAX_DIMENSION_LENGTH) {
			return Optional.empty();
		}
		try {
			return Optional.of(new XaeroWaypointMessage(
				author, Integer.parseInt(parts[3]), Integer.parseInt(parts[4]),
				Integer.parseInt(parts[5]), displayDimension(dimension)));
		} catch (NumberFormatException exception) {
			return Optional.empty();
		}
	}

	private static String displayName(String name) {
		return name.equals(DEATHPOINT_TRANSLATION_KEY) ? "Death" : name;
	}

	private static String displayDimension(String dimension) {
		return switch (dimension.toLowerCase(Locale.ROOT)) {
			case "internal-overworld-waypoints", "internal-overworld" -> "Overworld";
			case "internal-the-nether" -> "The Nether";
			default -> toTitleCase(dimension);
		};
	}

	private static String toTitleCase(String value) {
		StringBuilder titleCase = new StringBuilder(value.length());
		boolean capitalizeNext = true;
		for (char character : value.toLowerCase(Locale.ROOT).toCharArray()) {
			if (Character.isLetterOrDigit(character)) {
				titleCase.append(capitalizeNext ? Character.toTitleCase(character) : character);
				capitalizeNext = false;
			} else {
				titleCase.append(character);
				capitalizeNext = true;
			}
		}
		return titleCase.toString();
	}

	MessageEmbed toEmbed() {
		return new EmbedBuilder()
				.setAuthor(author)
				.setDescription(x + ", " + y + ", " + z + " in " + dimension)
				.setFooter(FOOTER_TEXT)
				.setColor(EMBED_COLOR)
				.build();
	}
}