package eu.hexasis.baseline.client.connection;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

final class TestRelayServer extends WebSocketServer {
	private static final Gson GSON = new Gson();

	private final CountDownLatch started = new CountDownLatch(1);
	private final BlockingQueue<String> receivedMessages = new LinkedBlockingQueue<>();
	private final int protocolVersion;

	TestRelayServer() {
		this(BaselineProtocol.VERSION);
	}

	TestRelayServer(int protocolVersion) {
		super(new InetSocketAddress("127.0.0.1", 0));
		this.protocolVersion = protocolVersion;
	}

	boolean awaitStarted() throws InterruptedException {
		return started.await(2, TimeUnit.SECONDS);
	}

	String awaitMessage(Duration timeout) throws InterruptedException {
		return receivedMessages.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
	}

	@Override
	public void onOpen(WebSocket connection, ClientHandshake handshake) {
	}

	@Override
	public void onClose(WebSocket connection, int code, String reason, boolean remote) {
	}

	@Override
	public void onMessage(WebSocket connection, String message) {
		if (BaselineProtocol.parseFrame(message).type().equals("HELLO")) {
			connection.send(frame("WELCOME", Map.of(
					"network_scope", "baseline",
					"server_scope", "survival",
					"general_channel_name", "general")));
			connection.send(frame("SYNC", Map.of(
					"snapshot_id", UUID.randomUUID().toString(),
					"chunk_index", 0,
					"chunk_count", 1,
					"online_players", List.of())));
			return;
		}
		receivedMessages.offer(message);
	}

	private String frame(String type, Object data) {
		JsonObject envelope = new JsonObject();
		envelope.addProperty("version", protocolVersion);
		envelope.addProperty("type", type);
		envelope.add("data", GSON.toJsonTree(data));
		return GSON.toJson(envelope);
	}

	@Override
	public void onError(WebSocket connection, Exception error) {
	}

	@Override
	public void onStart() {
		started.countDown();
	}
}