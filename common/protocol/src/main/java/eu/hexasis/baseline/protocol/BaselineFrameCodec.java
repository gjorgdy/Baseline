package eu.hexasis.baseline.protocol;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

final class BaselineFrameCodec {
	private static final Gson GSON = new Gson();

	private BaselineFrameCodec() {
	}

	static String encode(String type, Object data) {
		JsonObject envelope = new JsonObject();
		envelope.addProperty("version", BaselineProtocol.VERSION);
		envelope.addProperty("type", type);
		envelope.add("data", GSON.toJsonTree(data));
		return GSON.toJson(envelope);
	}

	static BaselineProtocol.Frame decode(String json) {
		if (json.length() > BaselineProtocol.MAX_FRAME_LENGTH) {
			throw new IllegalArgumentException("Frame is too long");
		}
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Frame must be a JSON object");
			}
			JsonObject envelope = parsed.getAsJsonObject();
			JsonElement protocolVersion = envelope.get("version");
			if (!envelope.has("version") || !envelope.get("version").isJsonPrimitive()
					|| !envelope.getAsJsonPrimitive("version").isNumber()
					|| protocolVersion.getAsInt() != BaselineProtocol.VERSION) {
				throw new IllegalArgumentException("Unsupported or missing protocol version (expected "
						+ BaselineProtocol.VERSION + ", received " + describeVersion(protocolVersion) + ")");
			}
			String type = BaselineProtocol.requireString(envelope, "type");
			if (!envelope.has("data") || !envelope.get("data").isJsonObject()) {
				throw new IllegalArgumentException("Frame data must be a JSON object");
			}
			return new BaselineProtocol.Frame(type, envelope.getAsJsonObject("data"));
		} catch (JsonParseException | NumberFormatException e) {
			throw new IllegalArgumentException("Malformed JSON frame", e);
		}
	}

	private static String describeVersion(JsonElement version) {
		if (version == null) {
			return "missing";
		}
		if (version.isJsonNull()) {
			return "null";
		}
		if (version.isJsonPrimitive() && version.getAsJsonPrimitive().isNumber()) {
			return version.getAsString();
		}
		return "non-numeric value";
	}
}