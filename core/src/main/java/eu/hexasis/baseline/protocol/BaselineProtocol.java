package eu.hexasis.baseline.protocol;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

public final class BaselineProtocol {
	public static final int VERSION = 1;
	public static final String GLOBAL_CHANNEL = "baseline/global";
	public static final String GLOBAL_COLOR_HEX = "#55FFFF";
	public static final String OFFLINE_COLOR_HEX = "#FF5555";
	public static final int MAX_FRAME_LENGTH = 16_384;
	public static final int MAX_MESSAGE_LENGTH = 2000;
	private static final Pattern SERVER_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
	private static final Gson GSON = new Gson();

	private BaselineProtocol() {
	}

	public record Frame(String type, JsonObject data, long timestamp) {
	}

	public static String frame(String type, Object data) {
		JsonObject envelope = new JsonObject();
		envelope.addProperty("version", VERSION);
		envelope.addProperty("type", type);
		envelope.add("data", GSON.toJsonTree(data));
		envelope.addProperty("timestamp", System.currentTimeMillis());
		return GSON.toJson(envelope);
	}

	public static Frame parseFrame(String json) {
		if (json.length() > MAX_FRAME_LENGTH) {
			throw new IllegalArgumentException("Frame is too long");
		}
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Frame must be a JSON object");
			}
			JsonObject envelope = parsed.getAsJsonObject();
			if (!envelope.has("version") || !envelope.get("version").isJsonPrimitive()
					|| !envelope.getAsJsonPrimitive("version").isNumber()
					|| envelope.get("version").getAsInt() != VERSION) {
				throw new IllegalArgumentException("Unsupported or missing protocol version");
			}
			String type = requireString(envelope, "type");
			if (!envelope.has("data") || !envelope.get("data").isJsonObject()) {
				throw new IllegalArgumentException("Frame data must be a JSON object");
			}
			if (!envelope.has("timestamp") || !envelope.get("timestamp").isJsonPrimitive()
					|| !envelope.getAsJsonPrimitive("timestamp").isNumber()) {
				throw new IllegalArgumentException("Frame timestamp must be a number");
			}
			return new Frame(type, envelope.getAsJsonObject("data"), envelope.get("timestamp").getAsLong());
		} catch (JsonParseException | NumberFormatException e) {
			throw new IllegalArgumentException("Malformed JSON frame", e);
		}
	}

	public static String requireString(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a string");
		}
		return value.getAsString();
	}

	public static String encodeChat(BaselineChatMessage message) {
		return frame("CHAT", Map.of(
				"source_server_id", message.sourceServerId(),
				"source_server_name", message.sourceServerName(),
				"channel", message.channel(),
				"player_uuid", message.playerUuid().toString(),
				"player_name", message.playerName(),
				"message", message.message()));
	}

	public static BaselineChatMessage decodeChat(String json) {
		return decodeChat(parseFrame(json));
	}

	public static BaselineChatMessage decodeChat(Frame frame) {
		if (!frame.type().equals("CHAT")) {
			throw new IllegalArgumentException("Expected a CHAT frame");
		}
		JsonObject data = frame.data();
		return new BaselineChatMessage(
				requireString(data, "source_server_id"),
				requireString(data, "source_server_name"),
				requireString(data, "channel"),
				UUID.fromString(requireString(data, "player_uuid")),
				requireString(data, "player_name"),
				requireString(data, "message"));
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
