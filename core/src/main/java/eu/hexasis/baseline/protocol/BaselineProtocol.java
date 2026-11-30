package eu.hexasis.baseline.protocol;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

public final class BaselineProtocol {
	public static final String GLOBAL_CHANNEL = "baseline/global";
	public static final String GLOBAL_COLOR_HEX = "#55FFFF";
	public static final String OFFLINE_COLOR_HEX = "#FF5555";
	public static final int MAX_LINE_LENGTH = 16_384;
	public static final int MAX_MESSAGE_LENGTH = 2000;
	private static final Pattern SERVER_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	private BaselineProtocol() {
	}

	public static String encode(String value) {
		return Base64.getUrlEncoder().withoutPadding()
				.encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}

	public static String decode(String value) {
		return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
	}

	public static String encodeChat(BaselineChatMessage message) {
		return "CHAT\t" + encode(message.sourceServerId())
				+ "\t" + encode(message.sourceServerName())
				+ "\t" + encode(message.channel())
				+ "\t" + encode(message.playerUuid().toString())
				+ "\t" + encode(message.playerName())
				+ "\t" + encode(message.message());
	}

	public static BaselineChatMessage decodeChat(String line) {
		String[] fields = line.split("\t", -1);
		if (fields.length != 7 || !fields[0].equals("CHAT")) {
			throw new IllegalArgumentException("Expected a CHAT frame with seven fields");
		}
		return new BaselineChatMessage(
				decode(fields[1]),
				decode(fields[2]),
				decode(fields[3]),
				UUID.fromString(decode(fields[4])),
				decode(fields[5]),
				decode(fields[6]));
	}

	public static boolean isValidServerId(String serverId) {
		return serverId.length() <= 128 && SERVER_ID_PATTERN.matcher(serverId).matches();
	}

	public static String channelForServer(String serverId) {
		return "baseline/" + serverId;
	}

	public static boolean isGlobalChannel(String channel) {
		return GLOBAL_CHANNEL.equals(channel);
	}

	public static boolean isOfflineChannel(String channel) {
		String prefix = "local/";
		return channel.startsWith(prefix) && isValidServerId(channel.substring(prefix.length()));
	}

	public static String offlineChannelForServer(String serverId) {
		return "local/" + serverId;
	}

	public static String channelLabel(String channel) {
		if (isOfflineChannel(channel)) {
			return "/";
		}
		String name = channel.substring(channel.lastIndexOf('/') + 1);
		return name.substring(0, 1).toUpperCase(Locale.ROOT);
	}

	public static String channelColorHex(String channel) {
		if (isOfflineChannel(channel)) {
			return OFFLINE_COLOR_HEX;
		}
		if (isGlobalChannel(channel)) {
			return GLOBAL_COLOR_HEX;
		}
		return serverColorHex(channel.substring(channel.lastIndexOf('/') + 1));
	}

	public static String serverColorHex(String serverId) {
		double hue = Integer.toUnsignedLong(serverId.hashCode()) % 36_000 / 100.0;
		double saturation = 0.72;
		double lightness = 0.68;
		double chroma = (1 - Math.abs(2 * lightness - 1)) * saturation;
		double hueSection = hue / 60.0;
		double secondComponent = chroma * (1 - Math.abs(hueSection % 2 - 1));
		double red;
		double green;
		double blue;
		if (hueSection < 1) {
			red = chroma;
			green = secondComponent;
			blue = 0;
		} else if (hueSection < 2) {
			red = secondComponent;
			green = chroma;
			blue = 0;
		} else if (hueSection < 3) {
			red = 0;
			green = chroma;
			blue = secondComponent;
		} else if (hueSection < 4) {
			red = 0;
			green = secondComponent;
			blue = chroma;
		} else if (hueSection < 5) {
			red = secondComponent;
			green = 0;
			blue = chroma;
		} else {
			red = chroma;
			green = 0;
			blue = secondComponent;
		}
		double lightnessOffset = lightness - chroma / 2;
		int rgb = (toColorChannel(red + lightnessOffset) << 16)
				| (toColorChannel(green + lightnessOffset) << 8)
				| toColorChannel(blue + lightnessOffset);
		return String.format(Locale.ROOT, "#%06X", rgb);
	}

	private static int toColorChannel(double value) {
		return (int) Math.round(value * 255);
	}
}
