package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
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
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineServerSocketIntegrationTest {
	private static final Duration FRAME_TIMEOUT = Duration.ofSeconds(3);
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@TempDir
	Path temporaryDirectory;

	private final List<TestWebSocketClient> clients = new ArrayList<>();
	private AccountService accounts;
	private BaselineServer owner;
	private BaselineServer.RelaySocketServer relay;

	@BeforeEach
	void startRelay() throws Exception {
		accounts = new AccountService(temporaryDirectory.resolve("relay-integration.sqlite"));
		owner = new BaselineServer(
				"127.0.0.1", 0, 0, new ChatScopeConfiguration("baseline", "general"), accounts, null);
		relay = owner.new RelaySocketServer(
				new InetSocketAddress("127.0.0.1", 0), 8, Duration.ofSeconds(5));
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
	@Tag("TestID=VCS-UT-RLY-003")
	void rejectsMissingAndInvalidServerCredentials() throws Exception {
		String token = accounts.registerServer("survival", "Survival");
		TestWebSocketClient missingTokenClient = connectClient();
		missingTokenClient.send(helloFrame("survival", "Survival", null));

		assertNotNull(missingTokenClient.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(missingTokenClient.awaitClosed(FRAME_TIMEOUT));

		TestWebSocketClient invalidTokenClient = connectClient();
		invalidTokenClient.send(helloFrame("survival", "Survival", "invalid-token"));

		assertNotNull(invalidTokenClient.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(invalidTokenClient.awaitClosed(FRAME_TIMEOUT));
		assertTrue(owner.connectedServerNames().isEmpty());
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-004")
	void rejectsDuplicateConnectedServerIdsWithoutDisconnectingTheOriginal() throws Exception {
		String token = accounts.registerServer("survival", "Survival");
		TestWebSocketClient originalClient = connectAuthenticatedServer("survival", "Survival", token);
		TestWebSocketClient duplicateClient = connectClient();
		duplicateClient.send(helloFrame("survival", "Survival", token));

		assertNotNull(duplicateClient.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(duplicateClient.awaitClosed(FRAME_TIMEOUT));
		assertTrue(originalClient.isOpen());
		assertEquals(Map.of("survival", "Survival"), owner.connectedServerNames());
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-005")
	void routesAllowedChannelsAndRejectsChannelsOutsideTheSourceServerScope() throws Exception {
		TestWebSocketClient survivalClient = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		TestWebSocketClient creativeClient = connectAuthenticatedServer(
				"creative", "Creative", accounts.registerServer("creative", "Creative"));

		survivalClient.send(messageFrame("survival/general", "local message"));
		BaselineChatMessage localMessage = readChat(survivalClient.awaitFrame("CHAT", FRAME_TIMEOUT));
		assertEquals("survival/general", localMessage.channel());
		assertNull(creativeClient.awaitFrame("CHAT", Duration.ofMillis(250)));

		survivalClient.send(messageFrame("baseline/general", "network message"));
		BaselineChatMessage survivalNetworkMessage = readChat(survivalClient.awaitFrame("CHAT", FRAME_TIMEOUT));
		BaselineChatMessage creativeNetworkMessage = readChat(creativeClient.awaitFrame("CHAT", FRAME_TIMEOUT));
		assertEquals("baseline/general", survivalNetworkMessage.channel());
		assertEquals("baseline/general", creativeNetworkMessage.channel());

		survivalClient.send(messageFrame("creative/general", "unauthorized message"));
		assertNotNull(survivalClient.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertNull(creativeClient.awaitFrame("CHAT", Duration.ofMillis(250)));
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-006")
	void removesAuthenticatedServerAfterItsSocketDisconnects() throws Exception {
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		assertEquals(Map.of("survival", "Survival"), owner.connectedServerNames());

		client.closeBlocking();

		assertTrue(awaitCondition(() -> owner.connectedServerNames().isEmpty(), Duration.ofSeconds(2)));
		assertFalse(client.isOpen());
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-007")
	void reportsMalformedFramesAndClosesConnectionsOnOversizedFrames() throws Exception {
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		client.send("not-json");

		assertNotNull(client.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(client.isOpen());

		client.send("x".repeat(BaselineProtocol.MAX_FRAME_LENGTH + 1));

		assertNotNull(client.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(client.awaitClosed(FRAME_TIMEOUT));
	}

	private TestWebSocketClient connectAuthenticatedServer(String serverId, String name, String token) throws Exception {
		TestWebSocketClient client = connectClient();
		client.send(helloFrame(serverId, name, token));
		assertNotNull(client.awaitFrame("WELCOME", FRAME_TIMEOUT));
		assertNotNull(client.awaitFrame("NICK_SYNC", FRAME_TIMEOUT));
		return client;
	}

	private TestWebSocketClient connectClient() throws Exception {
		TestWebSocketClient client = new TestWebSocketClient(URI.create("ws://127.0.0.1:" + relay.getPort()));
		clients.add(client);
		assertTrue(client.connectBlocking(2, java.util.concurrent.TimeUnit.SECONDS));
		assertTrue(client.awaitOpen(Duration.ofSeconds(2)));
		return client;
	}

	private static String helloFrame(String serverId, String name, String token) {
		Map<String, Object> registration = token == null
				? Map.of("server_id", serverId, "server_name", name)
				: Map.of("server_id", serverId, "server_name", name, "server_token", token);
		return BaselineProtocol.frame("HELLO", registration);
	}

	private static String messageFrame(String channel, String message) {
		BaselineUser user = new BaselineUser(PLAYER_ID, "Alex", Map.of("minecraft", PLAYER_ID.toString()));
		return BaselineProtocol.frame("MESSAGE", Map.of(
				"channel", channel,
				"user", BaselineProtocol.encodeUser(user),
				"message", message));
	}

	private static BaselineChatMessage readChat(String json) {
		assertNotNull(json);
		return BaselineProtocol.decodeChat(BaselineProtocol.parseFrame(json));
	}

	private static boolean awaitCondition(BooleanSupplier condition, Duration timeout) throws InterruptedException {
		long deadline = System.nanoTime() + timeout.toNanos();
		while (System.nanoTime() < deadline) {
			if (condition.getAsBoolean()) {
				return true;
			}
			Thread.sleep(10);
		}
		return condition.getAsBoolean();
	}
}