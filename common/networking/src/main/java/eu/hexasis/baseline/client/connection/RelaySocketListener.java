package eu.hexasis.baseline.client.connection;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.client.config.ClientConfig;
import eu.hexasis.baseline.client.config.ConfigCategory;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;

import java.io.IOException;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;

final class RelaySocketListener implements WebSocket.Listener {
	private static final Pattern CHANNEL_NAME_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	private final RelayConnection connection;
	private final ClientConfig config;
	private final CompletableFuture<Void> registration = new CompletableFuture<>();
	private final CompletableFuture<Void> closed = new CompletableFuture<>();
	private final StringBuilder text = new StringBuilder();
	private volatile boolean welcomed;
	private volatile WebSocket socket;
	private volatile boolean cancelled;

	RelaySocketListener(RelayConnection connection, ClientConfig config) {
		this.connection = connection;
		this.config = config;
	}

	CompletableFuture<Void> registration() {
		return registration;
	}

	CompletableFuture<Void> closed() {
		return closed;
	}

	@Override
	public void onOpen(WebSocket webSocket) {
		socket = webSocket;
		connection.setActiveSocket(webSocket);
		if (cancelled) {
			webSocket.abort();
			return;
		}
		JsonObject registrationData = new JsonObject();
		ConfigCategory thisServer = config.category("this_server");
		ConfigCategory whitelist = config.category("whitelist");
		registrationData.addProperty("server_name", thisServer.requireString("display_name"));
		registrationData.addProperty("platform", config.platformId());
		registrationData.addProperty("profile_picture_url", thisServer.string("profile_picture_url"));
		registrationData.addProperty("server_token", config.serverToken());
		registrationData.addProperty("whitelist_server_id", whitelist.string("server_id"));
		registrationData.addProperty("whitelist_role_id", whitelist.string("role_id", "whitelist"));
		String hello = BaselineProtocol.frame("HELLO", registrationData);
		webSocket.sendText(hello, true).whenComplete((ignored, error) -> {
			if (error != null) {
				fail(new IOException("Could not send server registration", error));
			}
		});
		webSocket.request(1);
	}

	@Override
	public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
		text.append(data);
		if (text.length() > BaselineProtocol.MAX_FRAME_LENGTH) {
			fail(new IOException("Relay frame is too long"));
			webSocket.abort();
			return CompletableFuture.completedFuture(null);
		}
		if (last) {
			String json = text.toString();
			text.setLength(0);
			try {
				Frame frame = BaselineProtocol.parseFrame(json);
				if (!welcomed) {
					if (frame.type().equals("WELCOME")) {
						String networkScope = requiredChannelName(frame.data(), "network_scope");
						String serverScope = requiredChannelName(frame.data(), "server_scope");
						String generalChannelName = requiredChannelName(frame.data(), "general_channel_name");
						connection.updateScopes(networkScope, serverScope, generalChannelName);
						connection.beginInitialSync();
						welcomed = true;
					} else if (frame.type().equals("ERROR")) {
						throw new IOException(BaselineProtocol.requireString(frame.data(), "message"));
					} else {
						throw new IOException("Expected WELCOME from the relay");
					}
				} else if (frame.type().equals("SYNC")) {
					if (connection.handleSyncSnapshot(frame)) {
						registration.complete(null);
					}
				} else {
					connection.handleServerFrame(frame);
				}
			} catch (IllegalArgumentException | IOException e) {
				fail(e instanceof IOException io ? io
						: new IOException("Malformed frame from the relay: " + e.getMessage(), e));
				webSocket.abort();
			}
		}
		webSocket.request(1);
		return CompletableFuture.completedFuture(null);
	}

	@Override
	public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
		fail(new IOException("Relay closed the connection: " + reason));
		closed.complete(null);
		return CompletableFuture.completedFuture(null);
	}

	@Override
	public void onError(WebSocket webSocket, Throwable error) {
		fail(new IOException("Relay WebSocket error", error));
		closed.complete(null);
	}

	void abort() {
		cancelled = true;
		WebSocket current = socket;
		if (current != null) {
			current.abort();
		}
	}

	private void fail(IOException error) {
		registration.completeExceptionally(error);
		closed.complete(null);
		abort();
	}

	private static String requiredChannelName(JsonObject data, String key) {
		String name = BaselineProtocol.requireString(data, key);
		if (name.length() > 128 || !CHANNEL_NAME_PATTERN.matcher(name).matches()) {
			throw new IllegalArgumentException(
					"Frame field '" + key + "' must be 1-128 characters of lowercase kebab case");
		}
		return name;
	}
}