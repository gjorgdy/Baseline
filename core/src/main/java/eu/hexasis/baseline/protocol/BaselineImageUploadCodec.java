package eu.hexasis.baseline.protocol;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class BaselineImageUploadCodec {
	private static final int MAGIC = 0x42494D47;
	private static final byte VERSION = 1;
	private static final Gson GSON = new Gson();

	private BaselineImageUploadCodec() {
	}

	public static ByteBuffer encode(BaselineImageUpload upload) {
		JsonObject metadata = new JsonObject();
		BaselineImageUploadMetadata uploadMetadata = upload.metadata();
		metadata.addProperty("channel", uploadMetadata.channel());
		metadata.add("user", BaselineProtocol.encodeUser(uploadMetadata.user()));
		metadata.addProperty("file_name", uploadMetadata.fileName());
		metadata.addProperty("content_type", uploadMetadata.contentType());
		metadata.addProperty("caption", uploadMetadata.caption());
		metadata.addProperty("byte_length", uploadMetadata.byteLength());
		byte[] headerBytes = GSON.toJson(metadata).getBytes(StandardCharsets.UTF_8);
		byte[] imageBytes = upload.imageBytes();
		int frameLength = BaselineImageUploadValidator.frameLength(headerBytes.length, imageBytes.length);
		ByteBuffer output = ByteBuffer.allocate(frameLength)
				.order(ByteOrder.BIG_ENDIAN);
		output.putInt(MAGIC);
		output.put(VERSION);
		output.putInt(headerBytes.length);
		output.put(headerBytes);
		output.put(imageBytes);
		return output.flip();
	}

	public static BaselineImageUpload decode(ByteBuffer binaryMessage) {
		if (binaryMessage == null) {
			throw new IllegalArgumentException("Image upload frame is missing");
		}
		ByteBuffer input = binaryMessage.slice().order(ByteOrder.BIG_ENDIAN);
		BaselineImageUploadValidator.validateIncomingFrameLength(input.remaining());
		if (input.getInt() != MAGIC) {
			throw new IllegalArgumentException("Image upload frame has an invalid signature");
		}
		if (input.get() != VERSION) {
			throw new IllegalArgumentException("Unsupported image upload frame version");
		}
		int headerLength = input.getInt();
		BaselineImageUploadValidator.validateHeaderLength(headerLength, input.remaining());
		byte[] headerBytes = new byte[headerLength];
		input.get(headerBytes);
		JsonElement parsed;
		try {
			parsed = JsonParser.parseString(new String(headerBytes, StandardCharsets.UTF_8));
		} catch (RuntimeException exception) {
			throw new IllegalArgumentException("Image upload metadata is malformed", exception);
		}
		if (!parsed.isJsonObject()) {
			throw new IllegalArgumentException("Image upload metadata must be an object");
		}
		BaselineImageUploadMetadata metadata = decodeMetadata(parsed.getAsJsonObject());
		BaselineImageUploadValidator.validateImageLength(metadata.byteLength(), input.remaining());
		byte[] imageBytes = new byte[input.remaining()];
		input.get(imageBytes);
		return new BaselineImageUpload(metadata, imageBytes);
	}

	private static BaselineImageUploadMetadata decodeMetadata(JsonObject data) {
		JsonElement user = data.get("user");
		if (user == null || !user.isJsonObject()) {
			throw new IllegalArgumentException("Image upload user must be an object");
		}
		JsonElement byteLength = data.get("byte_length");
		if (byteLength == null || !byteLength.isJsonPrimitive() || !byteLength.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Image upload byte_length must be an integer");
		}
		int length;
		try {
			length = new BigDecimal(byteLength.getAsString()).intValueExact();
		} catch (ArithmeticException | NumberFormatException exception) {
			throw new IllegalArgumentException("Image upload byte_length must be an integer", exception);
		}
		return new BaselineImageUploadMetadata(
				BaselineProtocol.requireString(data, "channel"),
				BaselineProtocol.decodeUser(user.getAsJsonObject()),
				BaselineProtocol.requireString(data, "file_name"),
				BaselineProtocol.requireString(data, "content_type"),
				BaselineProtocol.optionalString(data, "caption"),
				length);
	}
}