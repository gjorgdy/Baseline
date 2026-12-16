package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselinePrivateMessageTest {
	private static final Duration FRAME_TIMEOUT = Duration.ofSeconds(3);
	private static final UUID SENDER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID RECIPIENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID OTHER_RECIPIENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");

	@TempDir
	Path temporaryDirectory;

	private final List<TestWebSocketClient> clients = new ArrayList<>();
	private AccountService accounts;
	private RelaySocketServer relay;

	@BeforeEach
	void startRelay() throws Exception {
		accounts = new AccountService(temporaryDirectory.resolve("private-message-integration.sqlite"));
		relay = new RelaySocketServer(
				new InetSocketAddress("127.0.0.1", 0), 8, Duration.ofSeconds(5),
				new ChatScopeConfiguration("baseline", "general"), accounts, () -> null);
		relay.start();
		assertTrue(relay.awaitStarted());
	}

	@AfterEach
	void stopRelay() throws Exception {
		try {
			for (TestWebSocketClient client : clients) {
				if (client.isOpen()) {
					client.closeBlocking();
				}
			}
		} finally {
			try {
				if (relay != null) {
					relay.stop(1000);
				}
			} finally {
				if (accounts != null) {
					accounts.close();
				}
			}
		}
	}

	@Test
	@Tag("TestID=VCS-UT-PM-001")
	void deliversPrivateMessageToOnlinePlayerOnAnotherConnectedServer() throws Exception {
		TestWebSocketClient senderServer = connectAuthenticatedServer("survival", "Survival");
		TestWebSocketClient recipientServer = connectAuthenticatedServer("creative", "Creative");
		publishStatus(senderServer, "survival", "Survival", List.of(player(SENDER_ID, "Alex")));
		publishStatus(recipientServer, "creative", List.of(player(RECIPIENT_ID, "Sam")));
		awaitPresence(senderServer, "creative", "Sam", true);

		senderServer.send(privateMessageFrame(SENDER_ID, "Sam", "Hello across servers"));

		var delivery = recipientServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", FRAME_TIMEOUT);
		var result = senderServer.awaitFrame("PRIVATE_MESSAGE_RESULT", FRAME_TIMEOUT);
		assertNotNull(delivery);
		assertNotNull(result);
		assertEquals(RECIPIENT_ID.toString(), BaselineProtocol.parseFrame(delivery).data()
				.get("recipient_uuid").getAsString());
		assertEquals("Hello across servers", BaselineProtocol.parseFrame(delivery).data()
				.get("message").getAsString());
		var deliveryData = BaselineProtocol.parseFrame(delivery).data();
		var resultData = BaselineProtocol.parseFrame(result).data();
		assertEquals("Survival", deliveryData.get("source_server_name").getAsString());
		assertEquals("sent", resultData.get("status").getAsString());
		assertEquals(RECIPIENT_ID.toString(), resultData.get("recipient_uuid").getAsString());
		assertEquals("Hello across servers", resultData.get("private_message").getAsString());
		assertEquals("Survival", resultData.get("source_server_name").getAsString());
		assertEquals("Message sent.", resultData.get("message").getAsString());
		assertNull(senderServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", Duration.ofMillis(200)));
	}

	@Test
	@Tag("TestID=VCS-UT-PM-002")
	void rejectsUnavailableRecipientAndDoesNotStoreMessageForLaterDelivery() throws Exception {
		TestWebSocketClient senderServer = connectAuthenticatedServer("survival", "Survival");
		TestWebSocketClient recipientServer = connectAuthenticatedServer("creative", "Creative");
		publishStatus(senderServer, "survival", List.of(player(SENDER_ID, "Alex")));
		publishStatus(recipientServer, "creative", List.of());
		awaitPresence(senderServer, "survival", "Alex", true);

		senderServer.send(privateMessageFrame(SENDER_ID, "Sam", "Do not save this"));

		var result = senderServer.awaitFrame("PRIVATE_MESSAGE_RESULT", FRAME_TIMEOUT);
		assertNotNull(result);
		assertEquals("unavailable", BaselineProtocol.parseFrame(result).data().get("status").getAsString());
		assertNull(recipientServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", Duration.ofMillis(200)));

		publishStatus(recipientServer, "creative", List.of(player(RECIPIENT_ID, "Sam")));
		awaitPresence(senderServer, "creative", "Sam", true);
		assertNull(recipientServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", Duration.ofMillis(200)));
	}

	@Test
	@Tag("TestID=VCS-UT-PM-003")
	void rejectsInvalidAndAmbiguousRecipientNames() throws Exception {
		TestWebSocketClient senderServer = connectAuthenticatedServer("survival", "Survival");
		TestWebSocketClient creativeServer = connectAuthenticatedServer("creative", "Creative");
		TestWebSocketClient minigamesServer = connectAuthenticatedServer("minigames", "Minigames");
		publishStatus(senderServer, "survival", List.of(player(SENDER_ID, "Alex")));
		awaitPresence(senderServer, "survival", "Alex", true);
		publishStatus(creativeServer, "creative", List.of(player(RECIPIENT_ID, "Sam")));
		awaitPresence(senderServer, "creative", "Sam", true);
		publishStatus(minigamesServer, "minigames", List.of(player(OTHER_RECIPIENT_ID, "Sam")));
		awaitPresence(senderServer, "minigames", "Sam", true);

		senderServer.send(privateMessageFrame(SENDER_ID, "Bad Name", "Invalid target"));
		var invalidResult = senderServer.awaitFrame("PRIVATE_MESSAGE_RESULT", FRAME_TIMEOUT);
		assertNotNull(invalidResult);
		assertEquals("invalid_target", BaselineProtocol.parseFrame(invalidResult).data()
				.get("status").getAsString());

		senderServer.send(privateMessageFrame(SENDER_ID, "Sam", "Ambiguous target"));
		var ambiguousResult = senderServer.awaitFrame("PRIVATE_MESSAGE_RESULT", FRAME_TIMEOUT);
		assertNotNull(ambiguousResult);
		assertEquals("ambiguous", BaselineProtocol.parseFrame(ambiguousResult).data()
				.get("status").getAsString());

		senderServer.send(privateMessageFrame(SENDER_ID, "Sam@creative", "Use server-qualified target"));
		var qualifiedDelivery = creativeServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", FRAME_TIMEOUT);
		var qualifiedResult = senderServer.awaitFrame("PRIVATE_MESSAGE_RESULT", FRAME_TIMEOUT);
		assertNotNull(qualifiedDelivery);
		assertNotNull(qualifiedResult);
		assertEquals(RECIPIENT_ID.toString(), BaselineProtocol.parseFrame(qualifiedDelivery).data()
				.get("recipient_uuid").getAsString());
		assertEquals("sent", BaselineProtocol.parseFrame(qualifiedResult).data()
				.get("status").getAsString());
		assertNull(creativeServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", Duration.ofMillis(200)));
		assertNull(minigamesServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", Duration.ofMillis(200)));
	}

	@Test
	@Tag("TestID=VCS-UT-PM-004")
	void rejectsSenderUuidThatIsNotOnlineOnTheAuthenticatedSourceServer() throws Exception {
		TestWebSocketClient senderServer = connectAuthenticatedServer("survival", "Survival");
		TestWebSocketClient recipientServer = connectAuthenticatedServer("creative", "Creative");
		publishStatus(senderServer, "survival", List.of(player(SENDER_ID, "Alex")));
		publishStatus(recipientServer, "creative", List.of(player(RECIPIENT_ID, "Sam")));
		awaitPresence(senderServer, "survival", "Alex", true);

		senderServer.send(privateMessageFrame(OTHER_RECIPIENT_ID, "Sam", "Spoofed sender"));

		var result = senderServer.awaitFrame("PRIVATE_MESSAGE_RESULT", FRAME_TIMEOUT);
		assertNotNull(result);
		assertEquals("invalid_sender", BaselineProtocol.parseFrame(result).data().get("status").getAsString());
		assertNull(recipientServer.awaitFrame("PRIVATE_MESSAGE_DELIVER", Duration.ofMillis(200)));
	}

	private TestWebSocketClient connectAuthenticatedServer(String serverId, String name) throws Exception {
		String token = accounts.registerServer(serverId, name);
		TestWebSocketClient client = new TestWebSocketClient(
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		clients.add(client);
		assertTrue(client.connectBlocking(2, java.util.concurrent.TimeUnit.SECONDS));
		assertTrue(client.awaitOpen(Duration.ofSeconds(2)));
		client.send(BaselineProtocol.frame("HELLO", Map.of(
				"server_name", name,
				"platform", "minecraft",
				"server_token", token)));
		assertNotNull(client.awaitFrame("WELCOME", FRAME_TIMEOUT));
		assertNotNull(client.awaitFrame("SYNC", FRAME_TIMEOUT));
		return client;
	}

	private static void publishStatus(
			TestWebSocketClient client, String serverId, List<BaselineServerStatus.Player> players) {
		publishStatus(client, serverId, serverId, players);
	}

	private static void publishStatus(
			TestWebSocketClient client, String serverId, String serverName,
			List<BaselineServerStatus.Player> players) {
		client.send(BaselineProtocol.encodeServerStatus(
				new BaselineServerStatus(serverId, serverName, 10, 20, players)));
	}

	private static BaselineServerStatus.Player player(UUID id, String username) {
		return new BaselineServerStatus.Player(id, username);
	}

	private static String privateMessageFrame(UUID senderId, String recipientName, String message) {
		return BaselineProtocol.frame("PRIVATE_MESSAGE", Map.of(
				"sender_uuid", senderId.toString(),
				"recipient_name", recipientName,
				"message", message));
	}

	private static void awaitPresence(TestWebSocketClient client, String serverId, String username, boolean online)
			throws InterruptedException {
		long deadline = System.nanoTime() + FRAME_TIMEOUT.toNanos();
		while (System.nanoTime() < deadline) {
			long remaining = deadline - System.nanoTime();
			var frame = client.awaitFrame("PLAYER_PRESENCE", Duration.ofNanos(remaining));
			assertNotNull(frame);
			var data = BaselineProtocol.parseFrame(frame).data();
			if (serverId.equals(data.get("server_id").getAsString())
					&& username.equals(data.get("username").getAsString())) {
				assertEquals(online, data.get("online").getAsBoolean());
				return;
			}
		}
		assertTrue(false, "No player presence was received for " + username);
	}
}