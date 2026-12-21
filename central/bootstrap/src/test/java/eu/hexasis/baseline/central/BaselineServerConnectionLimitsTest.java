package eu.hexasis.baseline.central;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineServerConnectionLimitsTest {
	private RelaySocketServer relay;
	private final List<TestWebSocketClient> clients = new ArrayList<>();

	@AfterEach
	void stopRelay() throws Exception {
		for (TestWebSocketClient client : clients) {
			if (client.isOpen()) {
				client.closeBlocking();
			}
		}
		if (relay != null) {
			relay.stop(1000);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-001")
	void closesConnectionsThatDoNotSendHelloBeforeTheRegistrationDeadline() throws Exception {
		startRelay(2, Duration.ofMillis(500));
		TestWebSocketClient idleClient = connectClient();

		assertTrue(idleClient.awaitClosed(Duration.ofSeconds(3)));
		assertFalse(idleClient.isOpen());
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-002")
	void rejectsConnectionsAboveTheLimitAndReleasesCapacityAfterDisconnect() throws Exception {
		startRelay(1, Duration.ofSeconds(5));
		TestWebSocketClient firstClient = connectClient();
		TestWebSocketClient rejectedClient = new TestWebSocketClient(
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		clients.add(rejectedClient);
		rejectedClient.connectBlocking(2, TimeUnit.SECONDS);

		assertTrue(rejectedClient.awaitClosed(Duration.ofSeconds(3)));
		assertEquals(1013, rejectedClient.closeCode());
		assertTrue(firstClient.isOpen());

		firstClient.closeBlocking();
		TestWebSocketClient replacementClient = connectClient();
		assertTrue(replacementClient.isOpen());
		assertFalse(replacementClient.awaitClosed(Duration.ofMillis(200)));
	}

	private void startRelay(int maxConnections, Duration registrationTimeout) throws Exception {
		relay = new RelaySocketServer(
				new InetSocketAddress("127.0.0.1", 0), maxConnections, registrationTimeout,
				new ChatScopeConfiguration("baseline", "general"), null, () -> null);
		relay.start();
		assertTrue(relay.awaitStarted());
	}

	private TestWebSocketClient connectClient() throws Exception {
		TestWebSocketClient client = new TestWebSocketClient(
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		clients.add(client);
		assertTrue(client.connectBlocking(2, TimeUnit.SECONDS));
		assertTrue(client.awaitOpen(Duration.ofSeconds(2)));
		return client;
	}
}