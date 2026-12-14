package eu.hexasis.baseline.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

final class BaselineMentionCodec {
	private BaselineMentionCodec() {
	}

	static String encodeQuery(BaselineMentionQuery query) {
		if (query == null) {
			throw new IllegalArgumentException("Mention query must not be null");
		}
		return BaselineProtocol.frame("MENTION_QUERY", Map.of(
				"request_id", query.requestId().toString(),
				"prefix", query.prefix()));
	}

	static BaselineMentionQuery decodeQuery(BaselineProtocol.Frame frame) {
		if (!frame.type().equals("MENTION_QUERY")) {
			throw new IllegalArgumentException("Expected a MENTION_QUERY frame");
		}
		return new BaselineMentionQuery(
				canonicalUuid(frame.data(), "request_id"),
				BaselineProtocol.requireString(frame.data(), "prefix"));
	}

	static String encodeSuggestions(BaselineMentionSuggestions result) {
		if (result == null) {
			throw new IllegalArgumentException("Mention suggestions must not be null");
		}
		JsonObject data = new JsonObject();
		data.addProperty("request_id", result.requestId().toString());
		JsonArray suggestions = new JsonArray();
		for (BaselineMentionSuggestion suggestion : result.suggestions()) {
			JsonObject encodedSuggestion = new JsonObject();
			encodedSuggestion.addProperty("account_id", suggestion.accountId().toString());
			encodedSuggestion.addProperty("display_name", suggestion.displayName());
			encodedSuggestion.addProperty("role_color", suggestion.roleColor());
			suggestions.add(encodedSuggestion);
		}
		data.add("suggestions", suggestions);
		return BaselineProtocol.frame("MENTION_SUGGESTIONS", data);
	}

	static BaselineMentionSuggestions decodeSuggestions(BaselineProtocol.Frame frame) {
		if (!frame.type().equals("MENTION_SUGGESTIONS")) {
			throw new IllegalArgumentException("Expected a MENTION_SUGGESTIONS frame");
		}
		JsonElement suggestionsElement = frame.data().get("suggestions");
		if (suggestionsElement == null || !suggestionsElement.isJsonArray()) {
			throw new IllegalArgumentException("Frame field 'suggestions' must be an array");
		}
		JsonArray encodedSuggestions = suggestionsElement.getAsJsonArray();
		if (encodedSuggestions.size() > BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT) {
			throw new IllegalArgumentException("Mention suggestions exceed the supported result limit");
		}
		ArrayList<BaselineMentionSuggestion> suggestions = new ArrayList<>(encodedSuggestions.size());
		for (JsonElement element : encodedSuggestions) {
			if (!element.isJsonObject()) {
				throw new IllegalArgumentException("Mention suggestion entries must be objects");
			}
			JsonObject suggestion = element.getAsJsonObject();
			suggestions.add(new BaselineMentionSuggestion(
					canonicalUuid(suggestion, "account_id"),
					BaselineProtocol.requireString(suggestion, "display_name"),
					suggestion.has("role_color")
							? BaselineProtocol.requireString(suggestion, "role_color") : "#FFFFFF"));
		}
		return new BaselineMentionSuggestions(canonicalUuid(frame.data(), "request_id"), suggestions);
	}

	private static UUID canonicalUuid(JsonObject data, String key) {
		String value = BaselineProtocol.requireString(data, key);
		try {
			UUID uuid = UUID.fromString(value);
			if (!uuid.toString().equals(value)) {
				throw new IllegalArgumentException("Frame field '" + key + "' must be a canonical UUID");
			}
			return uuid;
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("Frame field '" + key + "' must be a canonical UUID", exception);
		}
	}
}