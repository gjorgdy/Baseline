package eu.hexasis.baseline.central;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import eu.hexasis.baseline.central.objects.IpGeolocation;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/** Performs bounded HTTPS geolocation requests to the configured public provider. */
final class IpGeolocationClient implements IpGeolocationLookup {
	private static final URI PROVIDER_ENDPOINT = URI.create("https://ipwho.is/");
	private static final String RESPONSE_FIELDS = "success,message,city,region,country,country_code,latitude,longitude";
	private static final int MAX_RESPONSE_BYTES = 16 * 1024;
	private final HttpClient httpClient;

	IpGeolocationClient() {
		httpClient = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(3))
				.followRedirects(HttpClient.Redirect.NEVER)
				.build();
	}

	@Override
	public Optional<IpGeolocation> lookup(String ipAddress) throws IOException, InterruptedException {
		String encodedAddress = URLEncoder.encode(ipAddress, StandardCharsets.UTF_8);
		URI requestUri = URI.create(PROVIDER_ENDPOINT + encodedAddress + "?fields=" + RESPONSE_FIELDS);
		HttpRequest request = HttpRequest.newBuilder(requestUri)
				.timeout(Duration.ofSeconds(5))
				.header("Accept", "application/json")
				.GET()
				.build();
		HttpResponse<java.io.InputStream> response = httpClient.send(
				request, HttpResponse.BodyHandlers.ofInputStream());
		try (var body = response.body()) {
			if (response.statusCode() != 200) {
				return Optional.empty();
			}
			byte[] responseBytes = body.readNBytes(MAX_RESPONSE_BYTES + 1);
			if (responseBytes.length > MAX_RESPONSE_BYTES) {
				return Optional.empty();
			}
			return decodeResponse(new String(responseBytes, StandardCharsets.UTF_8));
		}
	}

	static Optional<IpGeolocation> decodeResponse(String responseBody) {
		try {
			JsonElement parsed = JsonParser.parseString(responseBody);
			if (!parsed.isJsonObject()) {
				return Optional.empty();
			}
			JsonObject response = parsed.getAsJsonObject();
			JsonElement success = response.get("success");
			if (success == null || !success.isJsonPrimitive()
					|| !success.getAsJsonPrimitive().isBoolean() || !success.getAsBoolean()) {
				return Optional.empty();
			}
			String country = optionalString(response, "country");
			if (country.isBlank()) {
				return Optional.empty();
			}
			return Optional.of(new IpGeolocation(
					optionalString(response, "city"),
					optionalString(response, "region"),
					country,
					optionalString(response, "country_code"),
					requiredDouble(response, "latitude"),
					requiredDouble(response, "longitude")));
		} catch (RuntimeException exception) {
			return Optional.empty();
		}
	}

	private static String optionalString(JsonObject data, String key) {
		JsonElement value = data.get(key);
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
				? value.getAsString() : "";
	}

	private static double requiredDouble(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Geolocation response is missing numeric coordinates");
		}
		return value.getAsDouble();
	}
}