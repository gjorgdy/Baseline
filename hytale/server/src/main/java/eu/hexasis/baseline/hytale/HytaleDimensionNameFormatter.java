package eu.hexasis.baseline.hytale;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.client.config.ConfigCategory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class HytaleDimensionNameFormatter {
	private static final String PORTAL_INSTANCE_PREFIX = "instance-Portals-";
	private static final Pattern WORLD_INSTANCE_ID_SUFFIX = Pattern.compile(
			"-(?:[0-9a-f][ \\t]*){8}-(?:[0-9a-f][ \\t]*){4}-(?:[0-9a-f][ \\t]*){4}"
					+ "-(?:[0-9a-f][ \\t]*){4}-(?:[0-9a-f][ \\t]*){12}$",
			Pattern.CASE_INSENSITIVE);

	private HytaleDimensionNameFormatter() {
	}

	static String format(String worldName, ConfigCategory dimensionMappings) {
		String displayName = worldName;
		if (displayName.startsWith(PORTAL_INSTANCE_PREFIX)) {
			displayName = displayName.substring(PORTAL_INSTANCE_PREFIX.length());
		}
		displayName = WORLD_INSTANCE_ID_SUFFIX.matcher(displayName).replaceFirst("").trim();
		int slashLastIndex = displayName.lastIndexOf('/');
		String formattedName = slashLastIndex >= 0 ? displayName.substring(slashLastIndex + 1) : displayName;
		String configuredName = findConfiguredName(
				dimensionMappings, List.of(worldName, displayName, formattedName));
		if (configuredName != null) {
			return configuredName;
		}
		return formattedName
				.replaceAll("([a-z])([A-Z])", "$1 $2")
				.replaceAll("([A-Za-z])([0-9])", "$1 $2")
				.replace('_', ' ');
	}

	private static String findConfiguredName(ConfigCategory dimensionMappings, List<String> identifiers) {
		Map<String, String> mappings = new LinkedHashMap<>();
		JsonObject mappingValues = dimensionMappings.toJsonObject();
		for (Map.Entry<String, JsonElement> entry : mappingValues.entrySet()) {
			String value = dimensionMappings.string(entry.getKey());
			if (value == null) {
				throw new IllegalArgumentException(
						"Dimension mapping '" + entry.getKey() + "' must have a string name");
			}
			mappings.put(entry.getKey(), value);
		}

		for (String identifier : identifiers) {
			for (Map.Entry<String, String> mapping : mappings.entrySet()) {
				if (!hasWildcard(mapping.getKey()) && mapping.getKey().equalsIgnoreCase(identifier)) {
					return mapping.getValue();
				}
			}
		}

		String bestMatch = null;
		int bestSpecificity = -1;
		for (Map.Entry<String, String> mapping : mappings.entrySet()) {
			String pattern = mapping.getKey();
			if (!hasWildcard(pattern) || !matches(pattern, identifiers)) {
				continue;
			}
			int specificity = wildcardSpecificity(pattern);
			if (specificity > bestSpecificity) {
				bestMatch = mapping.getValue();
				bestSpecificity = specificity;
			}
		}
		return bestMatch;
	}

	private static boolean hasWildcard(String pattern) {
		return pattern.indexOf('*') >= 0 || pattern.indexOf('?') >= 0;
	}

	private static boolean matches(String glob, List<String> identifiers) {
		StringBuilder regex = new StringBuilder("^");
		for (int index = 0; index < glob.length(); index++) {
			char character = glob.charAt(index);
			if (character == '*') {
				regex.append(".*");
			} else if (character == '?') {
				regex.append('.');
			} else {
				regex.append(Pattern.quote(String.valueOf(character)));
			}
		}
		Pattern pattern = Pattern.compile(regex.append('$').toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
		return identifiers.stream().anyMatch(identifier -> pattern.matcher(identifier).matches());
	}

	private static int wildcardSpecificity(String pattern) {
		return (int) pattern.chars().filter(character -> character != '*' && character != '?').count();
	}
}