package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

final class TestWebSocketClient extends WebSocketClient {
	private final CountDownLatch opened = new CountDownLatch(1);
	private final CountDownLatch closed = new CountDownLatch(1);
	private volatile int closeCode = -1;
	private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();

	TestWebSocketClient(URI serverUri) {
		super(serverUri);
	}

	@Override
	public void onOpen(ServerHandshake handshake) {
		opened.countDown();
	}

	@Override
	public void onMessage(String message) {
		messages.offer(message);
	}

	@Override
	public void onClose(int code, String reason, boolean remote) {
		closeCode = code;
		closed.countDown();
	}

	int closeCode() {
		return closeCode;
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

	String awaitFrame(String type, Duration timeout) throws InterruptedException {
		long deadline = System.nanoTime() + timeout.toNanos();
		while (true) {
			long remaining = deadline - System.nanoTime();
			if (remaining <= 0) {
				return null;
			}
			String message = messages.poll(remaining, TimeUnit.NANOSECONDS);
			if (message == null) {
				return null;
			}
			try {
				if (BaselineProtocol.parseFrame(message).type().equals(type)) {
					return message;
				}
			} catch (IllegalArgumentException ignored) {
			}
		}
	}
}