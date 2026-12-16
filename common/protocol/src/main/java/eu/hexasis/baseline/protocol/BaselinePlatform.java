package eu.hexasis.baseline.protocol;

import java.util.Locale;

/** Game identity providers supported by Baseline server integrations. */
public enum BaselinePlatform {
	MINECRAFT("minecraft", "Minecraft"),
	HYTALE("hytale", "Hytale");

	private final String id;
	private final String displayName;

	BaselinePlatform(String id, String displayName) {
		this.id = id;
		this.displayName = displayName;
	}

	public String id() {
		return id;
	}

	public String displayName() {
		return displayName;
	}

	public static BaselinePlatform fromId(String id) {
		if (id == null) {
			throw new IllegalArgumentException("Game platform must not be null");
		}
		String normalized = id.toLowerCase(Locale.ROOT);
		for (BaselinePlatform platform : values()) {
			if (platform.id.equals(normalized)) {
				return platform;
			}
		}
		throw new IllegalArgumentException("Unsupported game platform: " + id);
	}
}