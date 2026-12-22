package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginRequest;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginResult;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageRequest;
import eu.hexasis.baseline.protocol.BaselineWhitelistSnapshot;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertAll;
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
	private RelaySocketServer relay;

	@BeforeEach
	void startRelay() throws Exception {
		accounts = new AccountService(temporaryDirectory.resolve("relay-integration.sqlite"));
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
	@Tag("TestID=VCS-UT-WSP-003")
	void acceptsCustomAndRootWebSocketPathsAndRejectsOtherPaths() throws Exception {
		relay.stop(1000);
		relay = new RelaySocketServer(new InetSocketAddress("127.0.0.1", 0), "/relay/v2",
				new ChatScopeConfiguration("baseline", "general"), accounts, () -> null, ignored -> { });
		relay.start();
		assertTrue(relay.awaitStarted());

		TestWebSocketClient customPathClient = new TestWebSocketClient(
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/relay/v2"));
		clients.add(customPathClient);
		assertTrue(customPathClient.connectBlocking(2, java.util.concurrent.TimeUnit.SECONDS));
		assertTrue(customPathClient.awaitOpen(FRAME_TIMEOUT));
		customPathClient.closeBlocking();

		TestWebSocketClient wrongPathClient = new TestWebSocketClient(
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		clients.add(wrongPathClient);
		wrongPathClient.connectBlocking(2, java.util.concurrent.TimeUnit.SECONDS);
		assertTrue(wrongPathClient.awaitClosed(FRAME_TIMEOUT));
		assertEquals(RelaySocketServer.REGISTRATION_TIMEOUT_CLOSE_CODE, wrongPathClient.closeCode());

		relay.stop(1000);
		relay = new RelaySocketServer(new InetSocketAddress("127.0.0.1", 0), "/",
				new ChatScopeConfiguration("baseline", "general"), accounts, () -> null, ignored -> { });
		relay.start();
		assertTrue(relay.awaitStarted());
		TestWebSocketClient rootPathClient = new TestWebSocketClient(
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/"));
		clients.add(rootPathClient);
		assertTrue(rootPathClient.connectBlocking(2, java.util.concurrent.TimeUnit.SECONDS));
		assertTrue(rootPathClient.awaitOpen(FRAME_TIMEOUT));
	}

	@Test
	@Tag("TestID=VCS-UT-SES-002")
	void recordsSessionsFromPlayerSnapshotsAndClosesThemWhenTheServerDisconnects() throws Exception {
		UUID accountId = accounts.create("Alex");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		client.send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
				"survival", "Survival", 10, 20, List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex")))));
		assertNotNull(client.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));
		assertTrue(awaitCondition(() -> {
			var recentActivity = relay.overviewActivity().getAsJsonArray("recentPlayerActivity");
			return !recentActivity.isEmpty()
					&& "join".equals(recentActivity.get(0).getAsJsonObject().get("type").getAsString());
		}, FRAME_TIMEOUT));
		var recentActivity = relay.overviewActivity().getAsJsonArray("recentPlayerActivity");
		assertEquals("Alex", recentActivity.get(0).getAsJsonObject().get("playerName").getAsString());
		assertNull(accounts.playerSessionHistory(accountId).getFirst().endedAtMillis());

		client.send(BaselineProtocol.encodeServerStatus(
				new BaselineServerStatus("survival", "Survival", 10, 20, List.of())));
		assertNotNull(client.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));
		assertTrue(awaitCondition(() -> "leave".equals(relay.overviewActivity()
				.getAsJsonArray("recentPlayerActivity").get(0).getAsJsonObject().get("type").getAsString()),
				FRAME_TIMEOUT));
		assertNotNull(accounts.playerSessionHistory(accountId).getFirst().endedAtMillis());

		client.send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
				"survival", "Survival", 10, 20, List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex")))));
		assertNotNull(client.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));
		client.closeBlocking();
		assertTrue(awaitCondition(() -> "leave".equals(relay.overviewActivity()
				.getAsJsonArray("recentPlayerActivity").get(0).getAsJsonObject().get("type").getAsString()),
				FRAME_TIMEOUT));
		assertTrue(awaitCondition(() -> {
			try {
				return accounts.playerSessionHistory(accountId).getFirst().endedAtMillis() != null;
			} catch (SQLException exception) {
				return false;
			}
		}, FRAME_TIMEOUT));
		assertEquals(2, accounts.playerSessionHistory(accountId).size());
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-009")
	void retainsTheLastServerHeartbeatAfterDisconnect() throws Exception {
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		long heartbeatWindowStart = System.currentTimeMillis();
		client.send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
				"survival", "Survival", 10, 20,
				List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex")))));
		assertNotNull(client.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));

		Long heartbeatAtMillis = relay.lastHeartbeatAtMillis("survival");
		assertNotNull(heartbeatAtMillis);
		assertTrue(heartbeatAtMillis >= heartbeatWindowStart);
		client.closeBlocking();
		assertTrue(awaitCondition(() -> relay.connectedServerNames().isEmpty(), FRAME_TIMEOUT));
		assertEquals(heartbeatAtMillis, relay.lastHeartbeatAtMillis("survival"));
	}

	@Test
	@Tag("TestID=VCS-UT-LOG-001")
	void logsRelayLogicButNotChatOrGameEvents() throws Exception {
		PrintStream originalOutput = System.out;
		ByteArrayOutputStream capturedOutput = new ByteArrayOutputStream();
		try (PrintStream testOutput = new PrintStream(capturedOutput, true, StandardCharsets.UTF_8)) {
			System.setOut(testOutput);
			TestWebSocketClient client = connectAuthenticatedServer(
					"survival", "Survival", accounts.registerServer("survival", "Survival"));
			assertNotNull(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT));
			client.send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
					"survival", "Survival", 10, 20, List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex")))));
			assertNotNull(client.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));
			client.send(BaselineProtocol.frame("USER_SUBSCRIBE", Map.of(
					"player_uuid", PLAYER_ID.toString(), "platform", "minecraft")));
			assertNotNull(client.awaitFrame("USER_UPDATE", FRAME_TIMEOUT));
			client.send(messageFrame("survival/general", "chat-content-must-not-be-logged"));
			assertNotNull(client.awaitFrame("CHAT", FRAME_TIMEOUT));
			client.send(BaselineProtocol.encodeEvent(new BaselineEvent(
					"survival", "Survival", "survival/general", 0xFF5555,
					"Player died", null, null, "game-event-content-must-not-be-logged")));
			assertNotNull(client.awaitFrame("EVENT", FRAME_TIMEOUT));

			String consoleOutput = capturedOutput.toString(StandardCharsets.UTF_8);
			assertAll(
					() -> assertTrue(consoleOutput.contains("[Logic] Server connected: Survival")),
					() -> assertTrue(consoleOutput.contains("[Logic] Initial sync sent to Survival")),
					() -> assertTrue(consoleOutput.contains("[Logic] Whitelist sync sent to Survival")),
					() -> assertTrue(consoleOutput.contains("[Logic] Server status updated for Survival")),
					() -> assertTrue(consoleOutput.contains("[Logic] Server Survival subscribed to online user")),
					() -> assertTrue(consoleOutput.contains("[Logic] Online profile updated for")),
					() -> assertFalse(consoleOutput.contains("chat-content-must-not-be-logged")),
					() -> assertFalse(consoleOutput.contains("Player died")),
					() -> assertFalse(consoleOutput.contains("game-event-content-must-not-be-logged")));
		} finally {
			System.setOut(originalOutput);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WSP-012")
	void logsWebSocketExceptionDetailsWhenTheExceptionHasNoMessage() {
		PrintStream originalOutput = System.out;
		ByteArrayOutputStream capturedOutput = new ByteArrayOutputStream();
		try (PrintStream testOutput = new PrintStream(capturedOutput, true, StandardCharsets.UTF_8)) {
			System.setOut(testOutput);
			relay.onError(null, new IOException(null, new ClassFormatError("Truncated class file")));
		} finally {
			System.setOut(originalOutput);
		}

		String consoleOutput = capturedOutput.toString(StandardCharsets.UTF_8);
		assertAll(
				() -> assertTrue(consoleOutput.contains("WebSocket error: java.io.IOException"), consoleOutput),
				() -> assertTrue(consoleOutput.contains("java.lang.ClassFormatError: Truncated class file"), consoleOutput));
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-003")
	void rejectsMissingAndInvalidServerCredentials() throws Exception {
		String token = accounts.registerServer("survival", "Survival");
		TestWebSocketClient missingTokenClient = connectClient();
		missingTokenClient.send(helloFrame("Survival", null));

		assertNotNull(missingTokenClient.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(missingTokenClient.awaitClosed(FRAME_TIMEOUT));

		TestWebSocketClient invalidTokenClient = connectClient();
		invalidTokenClient.send(helloFrame("Survival", "invalid-token"));

		assertNotNull(invalidTokenClient.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(invalidTokenClient.awaitClosed(FRAME_TIMEOUT));
		assertTrue(relay.connectedServerNames().isEmpty());
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-010")
	void rejectsConnectionsUsingTheCentralServerIdBeforeUpdatingMetadata() throws Exception {
		assertCentralServerIdRejected(CentralSettings.DEFAULT_SERVER_ID);
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-011")
	void rejectsConnectionsUsingACustomCentralServerId() throws Exception {
		String centralServerId = "realm-central";
		relay.stop(1000);
		relay = new RelaySocketServer(new InetSocketAddress("127.0.0.1", 0), "/baseline", centralServerId,
				new ChatScopeConfiguration("baseline", "general"), accounts, () -> null, ignored -> { });
		relay.start();
		assertTrue(relay.awaitStarted());

		assertCentralServerIdRejected(centralServerId);
	}

	@Test
	@Tag("TestID=VCS-UT-AUT-004")
	void resolvesRegisteredServerIdentityFromTokenWithoutClientSuppliedId() throws Exception {
		String token = accounts.registerServer("token-owned", "Token Owned");
		TestWebSocketClient client = connectClient();
		client.send(BaselineProtocol.frame("HELLO", Map.of(
				"server_name", "Token Owned",
				"platform", "minecraft",
				"server_token", token)));

		var welcome = BaselineProtocol.parseFrame(client.awaitFrame("WELCOME", FRAME_TIMEOUT));
		assertEquals("token-owned", welcome.data().get("server_scope").getAsString());
		assertNotNull(client.awaitFrame("SYNC", FRAME_TIMEOUT));
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-008")
	void reconnectingServerUpdatesRegisteredNameAndProfilePicture() throws Exception {
		String token = accounts.registerServer("survival", "Survival");
		TestWebSocketClient initialConnection = connectAuthenticatedServer("survival", "Survival", token);
		initialConnection.closeBlocking();
		assertTrue(awaitCondition(() -> relay.connectedServerNames().isEmpty(), Duration.ofSeconds(2)));

		String updatedName = "Renamed Survival";
		String updatedProfilePictureUrl = "https://example.com/survival.png";
		TestWebSocketClient reconnect = connectClient();
		reconnect.send(BaselineProtocol.frame("HELLO", Map.of(
				"server_name", updatedName,
				"platform", "minecraft",
				"server_token", token,
				"profile_picture_url", updatedProfilePictureUrl)));

		assertNotNull(reconnect.awaitFrame("WELCOME", FRAME_TIMEOUT));
		assertNotNull(reconnect.awaitFrame("SYNC", FRAME_TIMEOUT));
		assertEquals(updatedName, accounts.serverDisplayName("survival"));
		assertEquals(updatedProfilePictureUrl, accounts.serverProfilePictureUrl("survival"));
		assertEquals(Map.of("survival", updatedName), relay.connectedServerNames());
	}

	@Test
	@Tag("TestID=VCS-UT-RLY-004")
	void rejectsDuplicateConnectedServerIdsWithoutDisconnectingTheOriginal() throws Exception {
		String token = accounts.registerServer("survival", "Survival");
		TestWebSocketClient originalClient = connectAuthenticatedServer("survival", "Survival", token);
		TestWebSocketClient duplicateClient = connectClient();
		duplicateClient.send(helloFrame("Survival", token));

		assertNotNull(duplicateClient.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(duplicateClient.awaitClosed(FRAME_TIMEOUT));
		assertTrue(originalClient.isOpen());
		assertEquals(Map.of("survival", "Survival"), relay.connectedServerNames());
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
		assertEquals(Map.of("survival", "Survival"), relay.connectedServerNames());

		client.closeBlocking();

		assertTrue(awaitCondition(() -> relay.connectedServerNames().isEmpty(), Duration.ofSeconds(2)));
		assertFalse(client.isOpen());
	}

	@Test
	@Tag("TestID=VCS-UT-WSP-011")
	void gracefullyClosesConnectedServersAndFlushesTheirSessions() throws Exception {
		UUID accountId = accounts.create("Alex");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		client.send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
				"survival", "Survival", 10, 20, List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex")))));
		assertNotNull(client.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));
		assertNull(accounts.playerSessionHistory(accountId).getFirst().endedAtMillis());

		relay.shutdownGracefully(Duration.ofSeconds(2));
		relay = null;

		assertTrue(client.awaitClosed(FRAME_TIMEOUT));
		assertEquals(1001, client.closeCode());
		assertTrue(awaitCondition(() -> {
			try {
				return accounts.playerSessionHistory(accountId).getFirst().endedAtMillis() != null;
			} catch (SQLException exception) {
				return false;
			}
		}, FRAME_TIMEOUT));
		assertNotNull(accounts.playerSessionHistory(accountId).getFirst().endedAtMillis());
	}

	@Test
	@Tag("TestID=VCS-UT-SUB-001")
	void sendsOnlineSnapshotAndScopedUserUpdates() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerServer("creative", "Creative");
		accounts.registerRole(null, "blue", "Blue", "#336699", 0);
		UUID accountId = accounts.create("Alex");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		accounts.link(accountId, "discord", "123456789");
		accounts.grantRole(accountId, null, "blue");
		TestWebSocketClient survivalClient = connectClient();
		survivalClient.send(helloFrame("Survival", accounts.createServerToken("survival")));
		assertNotNull(survivalClient.awaitFrame("WELCOME", FRAME_TIMEOUT));
		var initialSync = BaselineProtocol.parseFrame(survivalClient.awaitFrame("SYNC", FRAME_TIMEOUT));
		TestWebSocketClient creativeClient = connectAuthenticatedServer(
				"creative", "Creative", accounts.createServerToken("creative"));

		assertTrue(initialSync.data().getAsJsonArray("online_players").isEmpty());
		assertFalse(initialSync.data().has("mention_users"));
		assertNull(survivalClient.awaitFrame("NICK_SYNC", Duration.ofMillis(100)));
		assertNull(survivalClient.awaitFrame("MENTION_SYNC", Duration.ofMillis(100)));

		survivalClient.send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
				"survival", "Survival", 10, 20,
				List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex")))));
		assertNotNull(survivalClient.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));
		assertNotNull(creativeClient.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT));
		survivalClient.send(BaselineProtocol.frame("USER_SUBSCRIBE", Map.of(
				"player_uuid", PLAYER_ID.toString(), "platform", "minecraft")));

		var initialUserUpdate = BaselineProtocol.parseFrame(survivalClient.awaitFrame("USER_UPDATE", FRAME_TIMEOUT));
		assertEquals("Alex", initialUserUpdate.data().get("nickname").getAsString());
		assertEquals("#336699", initialUserUpdate.data().get("role_color").getAsString());
		assertNull(creativeClient.awaitFrame("USER_UPDATE", Duration.ofMillis(150)));

		accounts.registerRole(null, "green", "Green", "#55AA55", 1);
		accounts.grantRole(accountId, null, "green");

		var changedUserUpdate = BaselineProtocol.parseFrame(survivalClient.awaitFrame("USER_UPDATE", FRAME_TIMEOUT));
		assertEquals("#55AA55", changedUserUpdate.data().get("role_color").getAsString());
		assertNull(survivalClient.awaitFrame("USER_UPDATE", Duration.ofMillis(200)));
		assertNull(creativeClient.awaitFrame("USER_UPDATE", Duration.ofMillis(200)));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-002")
	void roleGrantAndRevocationPushScopedAndGlobalWhitelistUpdates() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerServer("creative", "Creative");
		accounts.registerRole("survival", "whitelist", "Survival Whitelist", null);
		accounts.registerRole(null, "whitelist", "Global Whitelist", null);
		UUID accountId = accounts.create("Player");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		TestWebSocketClient survivalClient = connectAuthenticatedServer(
				"survival", "Survival", accounts.createServerToken("survival"));
		TestWebSocketClient creativeClient = connectAuthenticatedServer(
				"creative", "Creative", accounts.createServerToken("creative"));
		assertEquals(List.of(), whitelistPlayers(survivalClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		assertEquals(List.of(), whitelistPlayers(creativeClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));

		accounts.grantRole(accountId, "survival", "whitelist");

		assertEquals(List.of(PLAYER_ID.toString()),
				whitelistPlayers(survivalClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		assertNull(creativeClient.awaitFrame("WHITELIST_SYNC", Duration.ofMillis(250)));

		accounts.revokeRole(accountId, "survival", "whitelist");

		assertEquals(List.of(), whitelistPlayers(survivalClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		assertNull(creativeClient.awaitFrame("WHITELIST_SYNC", Duration.ofMillis(250)));

		accounts.grantRole(accountId, null, "whitelist");

		assertEquals(List.of(PLAYER_ID.toString()),
				whitelistPlayers(survivalClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		assertEquals(List.of(PLAYER_ID.toString()),
				whitelistPlayers(creativeClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));

		accounts.revokeRole(accountId, null, "whitelist");

		assertEquals(List.of(), whitelistPlayers(survivalClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		assertEquals(List.of(), whitelistPlayers(creativeClient.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-009")
	void linkingAScopedDiscordRolePushesAnUpdatedProfileSnapshot() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerRole("survival", "whitelist", "Survival Whitelist", "#336699");
		UUID accountId = accounts.create("Player");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		accounts.grantRole(accountId, "survival", "whitelist");
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.createServerToken("survival"));
		String initialSnapshot = client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT);
		assertEquals(List.of(PLAYER_ID.toString()), whitelistPlayers(initialSnapshot));

		accounts.linkDiscordRole("survival", "whitelist", "123456789012345678");

		String changedSnapshot = client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT);
		assertEquals(List.of(PLAYER_ID.toString()), whitelistPlayers(changedSnapshot));
		var profile = BaselineProtocol.decodeWhitelistSnapshot(BaselineProtocol.parseFrame(changedSnapshot))
				.players().getFirst();
		assertEquals("Player", profile.nickname());
		assertEquals("#336699", profile.colour());
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-010")
	void loginCheckReturnsCurrentUsernameNicknameColourAndScopedWhitelistDecision() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerRole("survival", "whitelist", "Survival Whitelist", "#336699");
		UUID accountId = accounts.create("PrivateNickname");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		accounts.grantRole(accountId, "survival", "whitelist");
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.createServerToken("survival"));
		assertEquals(List.of(PLAYER_ID.toString()),
				whitelistPlayers(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));

		UUID firstRequestId = UUID.fromString("00000000-0000-0000-0000-000000000201");
		client.send(BaselineProtocol.encodePlayerLoginRequest(
				new BaselinePlayerLoginRequest(firstRequestId, PLAYER_ID, "CurrentUsername")));
		BaselinePlayerLoginResult allowed = BaselineProtocol.decodePlayerLoginResult(
				BaselineProtocol.parseFrame(client.awaitFrame("PLAYER_LOGIN_RESULT", FRAME_TIMEOUT)));
		assertEquals(firstRequestId, allowed.requestId());
		assertEquals("CurrentUsername", allowed.username());
		assertEquals("PrivateNickname", allowed.nickname());
		assertEquals("#336699", allowed.colour());
		assertTrue(allowed.whitelisted());

		accounts.revokeRole(accountId, "survival", "whitelist");
		assertEquals(List.of(), whitelistPlayers(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		UUID secondRequestId = UUID.fromString("00000000-0000-0000-0000-000000000202");
		client.send(BaselineProtocol.encodePlayerLoginRequest(
				new BaselinePlayerLoginRequest(secondRequestId, PLAYER_ID, "RenamedUsername")));
		BaselinePlayerLoginResult denied = BaselineProtocol.decodePlayerLoginResult(
				BaselineProtocol.parseFrame(client.awaitFrame("PLAYER_LOGIN_RESULT", FRAME_TIMEOUT)));
		assertEquals("RenamedUsername", denied.username());
		assertFalse(denied.whitelisted());
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-018")
	void nicknameAndRoleProfileChangesRefreshWhitelistSnapshots() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerRole("survival", "whitelist", "Whitelist", "#336699", 1);
		UUID accountId = accounts.create("Old Nickname");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		accounts.grantRole(accountId, "survival", "whitelist");
		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.createServerToken("survival"));
		assertEquals(List.of(PLAYER_ID.toString()),
				whitelistPlayers(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));

		accounts.setNickname(accountId, "New Nickname");
		var renamedProfile = BaselineProtocol.decodeWhitelistSnapshot(
				BaselineProtocol.parseFrame(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)))
				.players().getFirst();
		assertEquals("New Nickname", renamedProfile.nickname());

		accounts.updateRoleDefinition("survival", "whitelist", "Member", "#ABCDEF", 5);
		var recoloredProfile = BaselineProtocol.decodeWhitelistSnapshot(
				BaselineProtocol.parseFrame(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)))
				.players().getFirst();
		assertEquals("#ABCDEF", recoloredProfile.colour());
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-019")
	void deletingWhitelistScopePushesEmptySnapshotAndDeniesLogin() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerServer("creative", "Creative");
		accounts.registerRole("survival", "whitelist", "Survival Whitelist", null);
		UUID accountId = accounts.create("Player");
		accounts.link(accountId, "minecraft", PLAYER_ID.toString());
		accounts.grantRole(accountId, "survival", "whitelist");
		TestWebSocketClient client = connectAuthenticatedServer(
				"creative", "Creative", accounts.createServerToken("creative"), "survival", "whitelist");
		assertEquals(List.of(PLAYER_ID.toString()),
				whitelistPlayers(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));

		accounts.deleteServer("survival");

		assertEquals(List.of(), whitelistPlayers(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		UUID requestId = UUID.fromString("00000000-0000-0000-0000-000000000250");
		client.send(BaselineProtocol.encodePlayerLoginRequest(
				new BaselinePlayerLoginRequest(requestId, PLAYER_ID, "Player")));
		BaselinePlayerLoginResult result = BaselineProtocol.decodePlayerLoginResult(
				BaselineProtocol.parseFrame(client.awaitFrame("PLAYER_LOGIN_RESULT", FRAME_TIMEOUT)));
		assertFalse(result.whitelisted());
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-005")
	void returnsBoundedCaseInsensitiveSuggestionsForOfflineDiscordLinkedAccounts() throws Exception {
		UUID namedAccountId = accounts.create("Alex Two");
		accounts.link(namedAccountId, "discord", "123456789012345678");
		UUID fallbackAccountId = accounts.create(null);
		accounts.link(fallbackAccountId, "discord", "234567890123456789");
		accounts.create("Alex Unlinked");
		UUID unrelatedAccountId = accounts.create("Sam");
		accounts.link(unrelatedAccountId, "discord", "345678901234567890");
		for (int index = 0; index < BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT + 1; index++) {
			UUID accountId = accounts.create(null);
			accounts.link(accountId, "discord", "9" + String.format(java.util.Locale.ROOT, "%017d", index + 1));
		}

		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		assertNotNull(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT));

		UUID namedQueryId = UUID.fromString("00000000-0000-0000-0000-000000000205");
		client.send(BaselineProtocol.encodeMentionQuery(new BaselineMentionQuery(namedQueryId, "aL")));
		String namedResponse = client.awaitFrame("MENTION_SUGGESTIONS", FRAME_TIMEOUT);
		assertNotNull(namedResponse);
		BaselineMentionSuggestions namedSuggestions = BaselineProtocol.decodeMentionSuggestions(
				BaselineProtocol.parseFrame(namedResponse));
		assertEquals(namedQueryId, namedSuggestions.requestId());
		assertEquals(List.of(new BaselineMentionSuggestion(namedAccountId, "Alex Two")),
				namedSuggestions.suggestions());
		assertFalse(namedResponse.contains("123456789012345678"));
		assertFalse(namedResponse.contains("discord_id"));
		assertFalse(namedResponse.contains("links"));

		UUID fallbackQueryId = UUID.fromString("00000000-0000-0000-0000-000000000208");
		client.send(BaselineProtocol.encodeMentionQuery(new BaselineMentionQuery(fallbackQueryId, "23")));
		BaselineMentionSuggestions fallbackSuggestions = BaselineProtocol.decodeMentionSuggestions(
				BaselineProtocol.parseFrame(client.awaitFrame("MENTION_SUGGESTIONS", FRAME_TIMEOUT)));
		assertEquals(List.of(new BaselineMentionSuggestion(fallbackAccountId, "234567890123456789")),
				fallbackSuggestions.suggestions());

		UUID boundedQueryId = UUID.fromString("00000000-0000-0000-0000-000000000206");
		client.send(BaselineProtocol.encodeMentionQuery(new BaselineMentionQuery(boundedQueryId, "9")));
		BaselineMentionSuggestions boundedSuggestions = BaselineProtocol.decodeMentionSuggestions(
				BaselineProtocol.parseFrame(client.awaitFrame("MENTION_SUGGESTIONS", FRAME_TIMEOUT)));
		assertEquals(boundedQueryId, boundedSuggestions.requestId());
		assertEquals(BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT, boundedSuggestions.suggestions().size());

		UUID emptyPrefixQueryId = UUID.fromString("00000000-0000-0000-0000-000000000209");
		client.send(BaselineProtocol.encodeMentionQuery(new BaselineMentionQuery(emptyPrefixQueryId, "")));
		BaselineMentionSuggestions emptyPrefixSuggestions = BaselineProtocol.decodeMentionSuggestions(
				BaselineProtocol.parseFrame(client.awaitFrame("MENTION_SUGGESTIONS", FRAME_TIMEOUT)));
		assertEquals(emptyPrefixQueryId, emptyPrefixSuggestions.requestId());
		assertEquals(BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT, emptyPrefixSuggestions.suggestions().size());
		assertTrue(emptyPrefixSuggestions.suggestions().contains(
				new BaselineMentionSuggestion(namedAccountId, "Alex Two")));
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-006")
	void rejectsMentionQueriesBeforeServerAuthentication() throws Exception {
		TestWebSocketClient client = connectClient();
		client.send(BaselineProtocol.encodeMentionQuery(new BaselineMentionQuery(
				UUID.fromString("00000000-0000-0000-0000-000000000207"), "Al")));

		var error = BaselineProtocol.parseFrame(client.awaitFrame("ERROR", FRAME_TIMEOUT));
		assertTrue(error.data().get("message").getAsString().contains("HELLO"));
		assertTrue(client.awaitClosed(FRAME_TIMEOUT));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-015")
	void registrationWhitelistRoleAndGlobalScopeApplyToSnapshotsAndLoginChecks() throws Exception {
		UUID scopedPlayer = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID globalPlayer = UUID.fromString("00000000-0000-0000-0000-000000000003");
		accounts.registerServer("survival", "Survival");
		accounts.registerRole("survival", "verified", "Verified", null);
		accounts.registerRole(null, "verified", "Global Verified", null);
		UUID scopedAccount = accounts.create("Scoped Player");
		accounts.link(scopedAccount, "minecraft", scopedPlayer.toString());
		accounts.grantRole(scopedAccount, "survival", "verified");
		UUID globalAccount = accounts.create("Global Player");
		accounts.link(globalAccount, "minecraft", globalPlayer.toString());
		accounts.grantRole(globalAccount, null, "verified");

		TestWebSocketClient client = connectAuthenticatedServer(
				"survival", "Survival", accounts.createServerToken("survival"), "*", "verified");
		assertEquals(List.of(globalPlayer.toString()),
				whitelistPlayers(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));

		UUID scopedRequestId = UUID.fromString("00000000-0000-0000-0000-000000000203");
		client.send(BaselineProtocol.encodePlayerLoginRequest(
				new BaselinePlayerLoginRequest(scopedRequestId, scopedPlayer, "ScopedPlayer")));
		BaselinePlayerLoginResult scopedResult = BaselineProtocol.decodePlayerLoginResult(
				BaselineProtocol.parseFrame(client.awaitFrame("PLAYER_LOGIN_RESULT", FRAME_TIMEOUT)));
		assertFalse(scopedResult.whitelisted());

		UUID globalRequestId = UUID.fromString("00000000-0000-0000-0000-000000000204");
		client.send(BaselineProtocol.encodePlayerLoginRequest(
				new BaselinePlayerLoginRequest(globalRequestId, globalPlayer, "GlobalPlayer")));
		BaselinePlayerLoginResult globalResult = BaselineProtocol.decodePlayerLoginResult(
				BaselineProtocol.parseFrame(client.awaitFrame("PLAYER_LOGIN_RESULT", FRAME_TIMEOUT)));
		assertTrue(globalResult.whitelisted());
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-016")
	void registrationCreatesMissingWhitelistRoleInItsConfiguredScope() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerServer("creative", "Creative");
		accounts.registerServer("minigames", "Minigames");

		connectAuthenticatedServer("survival", "Survival", accounts.createServerToken("survival"));
		connectAuthenticatedServer("creative", "Creative", accounts.createServerToken("creative"), "*",
				"network-member");
		connectAuthenticatedServer("minigames", "Minigames", accounts.createServerToken("minigames"), "survival",
				"operator");

		List<RoleDetails> roles = accounts.roleDetails();
		assertTrue(roles.contains(new RoleDetails("survival", "whitelist", "Whitelist", null, 0)));
		assertTrue(roles.contains(new RoleDetails(null, "network-member", "Network Member", null, 0)));
		assertTrue(roles.contains(new RoleDetails("survival", "operator", "Operator", null, 0)));
		assertFalse(roles.contains(new RoleDetails("minigames", "operator", "Operator", null, 0)));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-017")
	void registrationPreservesAnExistingWhitelistRoleDefinition() throws Exception {
		accounts.registerServer("survival", "Survival");
		accounts.registerRole("survival", "verified", "Existing Name", "#336699", 7);

		connectAuthenticatedServer("survival", "Survival", accounts.createServerToken("survival"), null,
				"verified");

		assertTrue(accounts.roleDetails().contains(
				new RoleDetails("survival", "verified", "Existing Name", "#336699", 7)));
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

	@Test
	@Tag("TestID=VCS-UT-HYT-007")
	void authenticatedHytaleServerGetsPlatformScopedWhitelistAndLoginResults() throws Exception {
		String serverId = "hytale-world";
		UUID hytalePlayerId = UUID.fromString("00000000-0000-0000-0000-000000000930");
		accounts.registerServer(serverId, "Hytale World");
		accounts.registerRole(serverId, "whitelist", "Whitelist", null);
		UUID accountId = accounts.create("Hytale Nickname");
		accounts.link(accountId, "hytale", hytalePlayerId.toString());
		accounts.grantRole(accountId, serverId, "whitelist");
		String token = accounts.createServerToken(serverId);

		TestWebSocketClient client = connectClient();
		client.send(BaselineProtocol.frame("HELLO", Map.of(
				"server_name", "Hytale World",
				"platform", "hytale",
				"server_token", token,
				"whitelist_role_id", "whitelist")));
		assertNotNull(client.awaitFrame("WELCOME", FRAME_TIMEOUT));
		assertNotNull(client.awaitFrame("SYNC", FRAME_TIMEOUT));
		client.send(BaselineProtocol.frame("WHITELIST_REQUEST", Map.of()));
		BaselineWhitelistSnapshot snapshot = BaselineProtocol.decodeWhitelistSnapshot(
				BaselineProtocol.parseFrame(client.awaitFrame("WHITELIST_SYNC", FRAME_TIMEOUT)));
		assertEquals("hytale", snapshot.platform());
		assertEquals(List.of(hytalePlayerId), snapshot.players().stream().map(profile -> profile.uuid()).toList());

		UUID requestId = UUID.randomUUID();
		client.send(BaselineProtocol.encodePlayerLoginRequest(new BaselinePlayerLoginRequest(
				requestId, hytalePlayerId, "HytaleGuest", "hytale")));
		var loginResult = BaselineProtocol.decodePlayerLoginResult(
				BaselineProtocol.parseFrame(client.awaitFrame("PLAYER_LOGIN_RESULT", FRAME_TIMEOUT)));
		assertTrue(loginResult.whitelisted());
		assertEquals("Hytale Nickname", loginResult.nickname());
		assertEquals("hytale", loginResult.platform());

		client.send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
				serverId, "Hytale World", 15, 20,
				List.of(new BaselineServerStatus.Player(hytalePlayerId, "HytaleGuest")), "hytale")));
		assertEquals("hytale", BaselineProtocol.decodePlayerPresence(
				BaselineProtocol.parseFrame(client.awaitFrame("PLAYER_PRESENCE", FRAME_TIMEOUT))).player().platform());
		client.send(BaselineProtocol.frame("USER_SUBSCRIBE", Map.of(
				"platform", "hytale", "player_uuid", hytalePlayerId.toString())));
		var userUpdate = BaselineProtocol.decodeUserUpdate(
				BaselineProtocol.parseFrame(client.awaitFrame("USER_UPDATE", FRAME_TIMEOUT)));
		assertEquals("hytale", userUpdate.platform());
		assertEquals("Hytale Nickname", userUpdate.nickname());
		client.send(BaselineProtocol.encodePrivateMessageRequest(new BaselinePrivateMessageRequest(
				hytalePlayerId, "HytaleGuest", "Private messages are deferred")));
		assertEquals("unavailable", BaselineProtocol.decodePrivateMessageResult(
				BaselineProtocol.parseFrame(client.awaitFrame("PRIVATE_MESSAGE_RESULT", FRAME_TIMEOUT))).status());

		client.send(BaselineProtocol.encodePlayerLoginRequest(new BaselinePlayerLoginRequest(
				UUID.randomUUID(), hytalePlayerId, "MinecraftGuest", "minecraft")));
		assertTrue(BaselineProtocol.parseFrame(client.awaitFrame("ERROR", FRAME_TIMEOUT))
				.data().get("message").getAsString().contains("platform does not match"));

		TestWebSocketClient wrongPlatformClient = connectClient();
		wrongPlatformClient.send(BaselineProtocol.frame("HELLO", Map.of(
				"server_name", "Hytale World",
				"platform", "minecraft",
				"server_token", token)));
		assertTrue(BaselineProtocol.parseFrame(wrongPlatformClient.awaitFrame("ERROR", FRAME_TIMEOUT))
				.data().get("message").getAsString().contains("another game platform"));
	}

	@Test
	@Tag("TestID=VCS-UT-LAT-001")
	void recordsMessageProcessingAndRelayFanoutWithoutLosingOrReorderingMessages() throws Exception {
		TestWebSocketClient sender = connectAuthenticatedServer(
				"survival", "Survival", accounts.registerServer("survival", "Survival"));
		TestWebSocketClient recipient = connectAuthenticatedServer(
				"creative", "Creative", accounts.registerServer("creative", "Creative"));

		int messageCount = 100;
		for (int index = 0; index < messageCount; index++) {
			sender.send(messageFrame("baseline/general", "latency-" + index));
		}
		for (int index = 0; index < messageCount; index++) {
			BaselineChatMessage message = readChat(recipient.awaitFrame("CHAT", FRAME_TIMEOUT));
			assertEquals("latency-" + index, message.message());
		}

		long metricsDeadline = System.nanoTime() + 2_000_000_000L;
		RelayPerformanceMetrics.Snapshot snapshot;
		do {
			snapshot = relay.performanceSnapshot();
			if (snapshot.messageProcessing().totalSamples() >= messageCount
					&& snapshot.relayFanout().totalSamples() >= messageCount) break;
			Thread.sleep(1);
		} while (System.nanoTime() < metricsDeadline);
		assertEquals(messageCount, snapshot.messageProcessing().totalSamples());
		assertEquals(messageCount, snapshot.messageProcessing().recentSamples());
		assertEquals(messageCount, snapshot.relayFanout().totalSamples());
		assertEquals(messageCount, snapshot.relayFanout().recentSamples());
		assertTrue(snapshot.messageProcessing().p50Nanos() > 0);
		assertTrue(snapshot.messageProcessing().p95Nanos() >= snapshot.messageProcessing().p50Nanos());
		assertTrue(snapshot.messageProcessing().p99Nanos() >= snapshot.messageProcessing().p95Nanos());
		assertTrue(snapshot.relayFanout().p50Nanos() > 0);
		assertTrue(snapshot.relayFanout().p95Nanos() >= snapshot.relayFanout().p50Nanos());
		assertTrue(snapshot.relayFanout().p99Nanos() >= snapshot.relayFanout().p95Nanos());
		assertTrue(snapshot.summary().contains("p99="));
		var chatVolume = accounts.chatRelayVolume(
				System.currentTimeMillis() - 60_000, System.currentTimeMillis() + 1, "survival");
		assertEquals(1, chatVolume.size());
		assertEquals(messageCount, chatVolume.getFirst().messages());
		assertEquals(0, chatVolume.getFirst().fanoutFailures());
	}

	private TestWebSocketClient connectAuthenticatedServer(String serverId, String name, String token) throws Exception {
		TestWebSocketClient client = connectClient();
		client.send(helloFrame(name, token));
		var welcome = BaselineProtocol.parseFrame(client.awaitFrame("WELCOME", FRAME_TIMEOUT));
		assertEquals(serverId, welcome.data().get("server_scope").getAsString());
		assertNotNull(client.awaitFrame("SYNC", FRAME_TIMEOUT));
		return client;
	}

	private TestWebSocketClient connectAuthenticatedServer(
			String serverId, String name, String token, String whitelistServerId, String whitelistRoleId)
			throws Exception {
		TestWebSocketClient client = connectClient();
		Map<String, Object> registration = whitelistServerId == null
				? Map.of("server_name", name, "platform", "minecraft",
						"server_token", token, "whitelist_role_id", whitelistRoleId)
				: Map.of("server_name", name, "platform", "minecraft", "server_token", token,
						"whitelist_server_id", whitelistServerId, "whitelist_role_id", whitelistRoleId);
		client.send(BaselineProtocol.frame("HELLO", registration));
		assertNotNull(client.awaitFrame("WELCOME", FRAME_TIMEOUT));
		assertNotNull(client.awaitFrame("SYNC", FRAME_TIMEOUT));
		return client;
	}

	private TestWebSocketClient connectClient() throws Exception {
		TestWebSocketClient client = new TestWebSocketClient(
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		clients.add(client);
		assertTrue(client.connectBlocking(2, java.util.concurrent.TimeUnit.SECONDS));
		assertTrue(client.awaitOpen(Duration.ofSeconds(2)));
		return client;
	}

	private void assertCentralServerIdRejected(String centralServerId) throws Exception {
		String registeredName = "Registered Central";
		String token = accounts.registerServer(centralServerId, registeredName);
		TestWebSocketClient client = connectClient();
		client.send(BaselineProtocol.frame("HELLO", Map.of(
				"server_name", "Spoofed Central",
				"platform", "minecraft",
				"server_token", token)));

		String errorFrame = client.awaitFrame("ERROR", FRAME_TIMEOUT);
		assertNotNull(errorFrame);
		var error = BaselineProtocol.parseFrame(errorFrame);
		assertTrue(error.data().get("message").getAsString().contains("Central Server ID"));
		assertTrue(client.awaitClosed(FRAME_TIMEOUT));
		assertTrue(relay.connectedServerNames().isEmpty());
		assertEquals(registeredName, accounts.serverDisplayName(centralServerId));
	}

	private static String helloFrame(String name, String token) {
		Map<String, Object> registration = token == null
				? Map.of("server_name", name, "platform", "minecraft")
				: Map.of("server_name", name, "platform", "minecraft", "server_token", token);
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

	private static List<String> whitelistPlayers(String json) {
		assertNotNull(json);
		BaselineWhitelistSnapshot snapshot = BaselineProtocol.decodeWhitelistSnapshot(
				BaselineProtocol.parseFrame(json));
		return snapshot.players().stream().map(profile -> profile.uuid().toString()).toList();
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