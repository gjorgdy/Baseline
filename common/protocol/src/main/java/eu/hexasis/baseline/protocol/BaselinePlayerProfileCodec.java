package eu.hexasis.baseline.protocol;

import com.google.gson.JsonObject;

final class BaselinePlayerProfileCodec {
	private BaselinePlayerProfileCodec() {
	}

	static void encodeFields(JsonObject data, String uuidField, BaselinePlayerProfile profile) {
		validate(profile);
		data.addProperty(uuidField, profile.uuid().toString());
		if (profile.nickname() == null) {
			data.add("nickname", null);
		} else {
			data.addProperty("nickname", profile.nickname());
		}
		data.addProperty("colour", profile.colour());
	}

	static BaselinePlayerProfile decodeFields(JsonObject data, String uuidField) {
		BaselinePlayerProfile profile = new BaselinePlayerProfile(
				BaselineProtocol.requireCanonicalUuid(data, uuidField),
				BaselineProtocol.optionalString(data, "nickname"),
				BaselineProtocol.requireString(data, "colour"));
		validate(profile);
		return profile;
	}

	static void validate(BaselinePlayerProfile profile) {
		if (profile == null || profile.uuid() == null) {
			throw new IllegalArgumentException("Player profile UUID must not be null");
		}
		if (profile.nickname() != null && (profile.nickname().length() > 128
				|| profile.nickname().chars().anyMatch(Character::isISOControl))) {
			throw new IllegalArgumentException("Player nickname must be at most 128 characters");
		}
		if (profile.colour() == null || !profile.colour().matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Player colour must use #RRGGBB format");
		}
	}
}