package eu.hexasis.baseline.hytale;

import java.util.Locale;
import java.util.regex.Pattern;

final class HytaleDimensionNameFormatter {
	private static final String PORTAL_INSTANCE_PREFIX = "instance-Portals-";
	private static final Pattern WORLD_INSTANCE_ID_SUFFIX = Pattern.compile(
			"-(?:[0-9a-f][ \\t]*){8}-(?:[0-9a-f][ \\t]*){4}-(?:[0-9a-f][ \\t]*){4}"
					+ "-(?:[0-9a-f][ \\t]*){4}-(?:[0-9a-f][ \\t]*){12}$",
			Pattern.CASE_INSENSITIVE);

	private HytaleDimensionNameFormatter() {
	}

	static String format(String worldName) {
		String displayName = worldName;
		if (displayName.toLowerCase(Locale.ROOT).contains("forgotten-temple")) {
			return "The Forgotten Temple";
		}
		if (displayName.startsWith(PORTAL_INSTANCE_PREFIX)) {
			displayName = displayName.substring(PORTAL_INSTANCE_PREFIX.length());
		}
		displayName = WORLD_INSTANCE_ID_SUFFIX.matcher(displayName).replaceFirst("").trim();
		int slashLastIndex = displayName.lastIndexOf('/');
		String formattedName = slashLastIndex >= 0 ? displayName.substring(slashLastIndex + 1) : displayName;
		if (formattedName.equalsIgnoreCase("default")) {
			return "Orbis";
		}
		return formattedName
				.replaceAll("([a-z])([A-Z])", "$1 $2")
				.replaceAll("([A-Za-z])([0-9])", "$1 $2")
				.replace('_', ' ');
	}
}