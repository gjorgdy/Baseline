package eu.hexasis.baseline.central.objects;

/** Approximate, privacy-rounded location returned for a player session IP address. */
public record IpGeolocation(
		String city,
		String region,
		String country,
		String countryCode,
		double latitude,
		double longitude) {
	public IpGeolocation {
		city = normalizedLabel(city, 128);
		region = normalizedLabel(region, 128);
		country = normalizedLabel(country, 128);
		countryCode = normalizedLabel(countryCode, 3);
		if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90
				|| !Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
			throw new IllegalArgumentException("Geolocation coordinates are invalid");
		}
		latitude = roundToTenth(latitude);
		longitude = roundToTenth(longitude);
	}

	private static String normalizedLabel(String value, int maxLength) {
		if (value == null) {
			return "";
		}
		String label = value.strip();
		if (label.length() > maxLength) {
			throw new IllegalArgumentException("Geolocation label is too long");
		}
		return label;
	}

	private static double roundToTenth(double coordinate) {
		return Math.round(coordinate * 10) / 10.0;
	}
}