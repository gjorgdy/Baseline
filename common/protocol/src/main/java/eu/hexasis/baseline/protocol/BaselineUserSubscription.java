package eu.hexasis.baseline.protocol;

import java.util.UUID;

/** Identifies one online player profile subscription by game platform and player UUID. */
public record BaselineUserSubscription(String platform, UUID playerId) {
	public BaselineUserSubscription {
		BaselinePlatform.fromId(platform);
		if (playerId == null) {
			throw new IllegalArgumentException("Subscribed player UUID must not be null");
		}
	}
}