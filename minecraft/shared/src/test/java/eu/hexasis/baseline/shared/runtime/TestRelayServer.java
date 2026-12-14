package eu.hexasis.baseline.shared.runtime;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineSyncChunk;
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
	private final CountDownLatch started = new CountDownLatch(1);
	private final BlockingQueue<String> receivedMessages = new LinkedBlockingQueue<>();

	TestRelayServer() {
		super(new InetSocketAddress("127.0.0.1", 0));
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
		BaselineProtocol.Frame frame = BaselineProtocol.parseFrame(message);
		if (frame.type().equals("HELLO")) {
			connection.send(BaselineProtocol.frame("WELCOME", Map.of(
					"network_scope", "baseline",
					"server_scope", "survival",
					"general_channel_name", "general")));
			connection.send(BaselineProtocol.encodeSyncChunk(new BaselineSyncChunk(
					UUID.randomUUID().toString(), 0, 1, List.of())));
			return;
		}
		receivedMessages.offer(message);
		if (frame.type().equals("MENTION_QUERY")) {
			BaselineMentionQuery query = BaselineProtocol.decodeMentionQuery(frame);
			connection.send(BaselineProtocol.encodeMentionSuggestions(new BaselineMentionSuggestions(
					query.requestId(), List.of(new BaselineMentionSuggestion(
							UUID.fromString("00000000-0000-0000-0000-000000000099"), "Alex")))));
		}
	}

	@Override
	public void onError(WebSocket connection, Exception error) {
	}

	@Override
	public void onStart() {
		started.countDown();
	}
}