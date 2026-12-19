package eu.hexasis.baseline.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import eu.hexasis.baseline.protocol.BaselinePlatform;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shared relay configuration containing platform identity and central-server connection settings. */
public class ClientConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
	private static final String DEFAULT_CENTRAL_SERVER_URL = "ws://127.0.0.1:25579/baseline";

	private final Map<String, ConfigCategory> categories;
	private final ConfigCategory platform;
	private final ConfigCategory centralServer;

	protected ClientConfig(JsonObject configuration) {
		JsonObject normalizedConfiguration = normalizeConfiguration(configuration);
		Map<String, ConfigCategory> parsedCategories = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> entry : normalizedConfiguration.entrySet()) {
			parsedCategories.put(entry.getKey(), new ConfigCategory(entry.getValue().getAsJsonObject()));
		}
		categories = Collections.unmodifiableMap(parsedCategories);
		platform = requiredCategory("platform");
		centralServer = requiredCategory("central_server");
		validatePlatform();
		validateCentralServer();
	}

	public static ClientConfig loadOrCreate(Path configFile, String platform) throws IOException {
		return load(configFile, platform, true);
	}

	public static ClientConfig loadOrDefault(Path configFile, String platform) throws IOException {
		return load(configFile, platform, false);
	}

	public static ClientConfig fromJson(JsonObject configuration) {
		return new ClientConfig(configuration);
	}

	public ConfigCategory platform() {
		return platform;
	}

	public ConfigCategory centralServer() {
		return centralServer;
	}

	/** Returns a registered object-valued category, or an empty category if it is absent. */
	public ConfigCategory category(String name) {
		return categories.getOrDefault(name, ConfigCategory.empty());
	}

	public Map<String, ConfigCategory> categories() {
		return categories;
	}

	public String platformId() {
		return platform.requireString("id");
	}

	public URI endpoint() {
		return URI.create(centralServer.requireString("url"));
	}

	public String serverToken() {
		return centralServer.string("access_token");
	}

	protected static JsonObject defaultClientConfiguration(String platform) {
		JsonObject configuration = new JsonObject();

		JsonObject platformConfiguration = new JsonObject();
		platformConfiguration.addProperty("id", platform);
		configuration.add("platform", platformConfiguration);

		JsonObject centralServerConfiguration = new JsonObject();
		centralServerConfiguration.addProperty("url", DEFAULT_CENTRAL_SERVER_URL);
		centralServerConfiguration.add("access_token", null);
		configuration.add("central_server", centralServerConfiguration);
		return configuration;
	}

	protected static JsonObject loadConfiguration(
			Path configFile, JsonObject defaultConfiguration, boolean createIfMissing) throws IOException {
		if (Files.exists(configFile)) {
			try {
				JsonElement parsed = JsonParser.parseString(Files.readString(configFile));
				if (!parsed.isJsonObject()) {
					throw new IllegalArgumentException("Config must be a JSON5 object");
				}
				return mergeDefaults(defaultConfiguration, normalizeConfiguration(parsed.getAsJsonObject()));
			} catch (JsonParseException | IllegalArgumentException e) {
				throw new IOException("Invalid client config at " + configFile + ": " + e.getMessage(), e);
			}
		}

		JsonObject configuration = defaultConfiguration.deepCopy();
		if (createIfMissing) {
			Path parent = configFile.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(configFile, GSON.toJson(configuration));
		}
		return configuration;
	}

	protected static JsonObject mergeDefaults(JsonObject defaults, JsonObject configured) {
		JsonObject merged = defaults.deepCopy();
		for (Map.Entry<String, JsonElement> entry : configured.entrySet()) {
			JsonElement defaultValue = defaults.get(entry.getKey());
			JsonElement configuredValue = entry.getValue();
			if (defaultValue != null && defaultValue.isJsonObject() && configuredValue.isJsonObject()) {
				merged.add(entry.getKey(), mergeDefaults(defaultValue.getAsJsonObject(), configuredValue.getAsJsonObject()));
			} else {
				merged.add(entry.getKey(), configuredValue.deepCopy());
			}
		}
		return merged;
	}

	private static ClientConfig load(Path configFile, String platform, boolean createIfMissing) throws IOException {
		JsonObject defaults = defaultClientConfiguration(BaselinePlatform.fromId(platform).id());
		return new ClientConfig(loadConfiguration(configFile, defaults, createIfMissing));
	}

	private static JsonObject normalizeConfiguration(JsonObject configuration) {
		JsonObject normalizedConfiguration = configuration.deepCopy();
		JsonElement platformValue = normalizedConfiguration.get("platform");
		if (platformValue != null && platformValue.isJsonPrimitive()
				&& platformValue.getAsJsonPrimitive().isString()) {
			JsonObject platformConfiguration = new JsonObject();
			platformConfiguration.add("id", platformValue.deepCopy());
			normalizedConfiguration.add("platform", platformConfiguration);
		}
		for (Map.Entry<String, JsonElement> entry : normalizedConfiguration.entrySet()) {
			if (!entry.getValue().isJsonObject()) {
				throw new IllegalArgumentException("Configuration category '" + entry.getKey() + "' must be an object");
			}
		}
		return normalizedConfiguration;
	}

	private ConfigCategory requiredCategory(String name) {
		ConfigCategory category = categories.get(name);
		if (category == null) {
			throw new IllegalArgumentException("Missing configuration category '" + name + "'");
		}
		return category;
	}

	private void validatePlatform() {
		BaselinePlatform.fromId(platform.requireString("id"));
	}

	private void validateCentralServer() {
		URI uri = endpoint();
		if (!("ws".equalsIgnoreCase(uri.getScheme()) || "wss".equalsIgnoreCase(uri.getScheme()))
				|| uri.getHost() == null) {
			throw new IllegalArgumentException("Central server URL must be a ws:// or wss:// URL with a host");
		}
		String serverToken = serverToken();
		if (serverToken != null && (serverToken.isBlank() || serverToken.length() > 256)) {
			throw new IllegalArgumentException("Central server access token must be 1-256 non-blank characters");
		}
	}
}