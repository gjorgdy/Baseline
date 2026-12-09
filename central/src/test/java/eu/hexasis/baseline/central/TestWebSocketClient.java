package eu.hexasis.baseline.central;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class TestWebSocketClient extends WebSocketClient {
	private final CountDownLatch opened = new CountDownLatch(1);
	private final CountDownLatch closed = new CountDownLatch(1);

	TestWebSocketClient(URI serverUri) {
		super(serverUri);
	}

	@Override
	public void onOpen(ServerHandshake handshake) {
		opened.countDown();
	}

	@Override
	public void onMessage(String message) {
	}

	@Override
	public void onClose(int code, String reason, boolean remote) {
		closed.countDown();
	}

	@Override
	public void onError(Exception error) {
	}

	boolean awaitOpen(Duration timeout) throws InterruptedException {
		return opened.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
	}

	boolean awaitClosed(Duration timeout) throws InterruptedException {
		return closed.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
	}
}