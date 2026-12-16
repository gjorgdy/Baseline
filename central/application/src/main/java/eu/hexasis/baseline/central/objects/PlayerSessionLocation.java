package eu.hexasis.baseline.central.objects;

/** Aggregated session and player counts for one rounded geolocation. */
public record PlayerSessionLocation(
		String city,
		String region,
		String country,
		String countryCode,
		double latitude,
		double longitude,
		long sessionCount,
		long playerCount) {
}