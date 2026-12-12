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
		envelope.addProperty("timestamp", System.currentTimeMillis());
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
			if (!envelope.has("version") || !envelope.get("version").isJsonPrimitive()
					|| !envelope.getAsJsonPrimitive("version").isNumber()
					|| envelope.get("version").getAsInt() != BaselineProtocol.VERSION) {
				throw new IllegalArgumentException("Unsupported or missing protocol version");
			}
			String type = BaselineProtocol.requireString(envelope, "type");
			if (!envelope.has("data") || !envelope.get("data").isJsonObject()) {
				throw new IllegalArgumentException("Frame data must be a JSON object");
			}
			if (!envelope.has("timestamp") || !envelope.get("timestamp").isJsonPrimitive()
					|| !envelope.getAsJsonPrimitive("timestamp").isNumber()) {
				throw new IllegalArgumentException("Frame timestamp must be a number");
			}
			return new BaselineProtocol.Frame(
					type, envelope.getAsJsonObject("data"), envelope.get("timestamp").getAsLong());
		} catch (JsonParseException | NumberFormatException e) {
			throw new IllegalArgumentException("Malformed JSON frame", e);
		}
	}
}