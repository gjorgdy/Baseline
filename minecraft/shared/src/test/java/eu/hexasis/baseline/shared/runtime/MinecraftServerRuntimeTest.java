package eu.hexasis.baseline.shared.runtime;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginResult;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.server.config.GameServerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MinecraftServerRuntimeTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@TempDir
	Path temporaryDirectory;

	@BeforeEach
	void clearRegistry() {
		Registry.clear();
	}

	@AfterEach
	void clearRegistryAfterTest() {
		Registry.clear();
	}

	@Test
	@Tag("TestID=VCS-UT-LGN-001")
	void deniesOfflineLoginWhenNoCachedProfileExistsAndWhitelistIsDisabled() {
		Object server = new Object();
		MinecraftServerRuntime<Object> runtime = new MinecraftServerRuntime<>();
		TestHost host = new TestHost(temporaryDirectory.resolve("player_cache.json"), false);
		runtime.onServerStarting(server, host);

		try {
			assertFalse(runtime.isPlayerAllowedToJoin("Player", PLAYER_ID));
		} finally {
			runtime.onServerStopping(server, host);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-LGN-002")
	void allowsOfflineLoginFromCachedProfileWhenWhitelistIsDisabled() throws Exception {
		Object server = new Object();
		MinecraftServerRuntime<Object> runtime = new MinecraftServerRuntime<>();
		TestHost host = new TestHost(temporaryDirectory.resolve("player_cache.json"), false);
		runtime.onServerStarting(server, host);

		try {
			runtime.whitelistCache().updatePlayer(
					new BaselinePlayerProfile(PLAYER_ID, "CachedNickname", "#336699"), false);
			assertTrue(runtime.isPlayerAllowedToJoin("Player", PLAYER_ID));
			assertEquals("CachedNickname", Registry.displayNameFor(PLAYER_ID, "Player"));
			assertEquals("#336699", Registry.roleColorFor(PLAYER_ID));
		} finally {
			runtime.onServerStopping(server, host);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-LGN-003")
	void waitsForCentralProfileResultInsteadOfTimingOut() throws Exception {
		CompletableFuture<BaselinePlayerLoginResult> centralResult = new CompletableFuture<>();
		CountDownLatch lookupStarted = new CountDownLatch(1);
		CompletableFuture<BaselinePlayerLoginResult> waitingLookup = CompletableFuture.supplyAsync(() -> {
			lookupStarted.countDown();
			try {
				return PlayerLoginProfileResolver.awaitCentralResult(centralResult);
			} catch (InterruptedException | ExecutionException e) {
				throw new CompletionException(e);
			}
		});
		BaselinePlayerLoginResult result = new BaselinePlayerLoginResult(
				UUID.fromString("00000000-0000-0000-0000-000000000010"), PLAYER_ID,
				"Player", "Nickname", "#336699", false, List.of());

		try {
			assertTrue(lookupStarted.await(1, TimeUnit.SECONDS));
			assertFalse(waitingLookup.isDone());
		} finally {
			centralResult.complete(result);
		}

		assertEquals(result, waitingLookup.get(1, TimeUnit.SECONDS));
	}

	@Test
	@Tag("TestID=VCS-UT-LGN-004")
	void enforcesWhitelistAgainstTheCachedProfileWhenRelayIsOffline() throws Exception {
		Object server = new Object();
		MinecraftServerRuntime<Object> runtime = new MinecraftServerRuntime<>();
		TestHost host = new TestHost(temporaryDirectory.resolve("player_cache.json"), true);
		runtime.onServerStarting(server, host);
		BaselinePlayerProfile profile = new BaselinePlayerProfile(PLAYER_ID, "CachedNickname", "#336699");

		try {
			runtime.whitelistCache().updatePlayer(profile, false);
			assertFalse(runtime.isPlayerAllowedToJoin("Player", PLAYER_ID));
			runtime.whitelistCache().updatePlayer(profile, true);
			assertTrue(runtime.isPlayerAllowedToJoin("Player", PLAYER_ID));
		} finally {
			runtime.onServerStopping(server, host);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-PM-012")
	void refreshesPlayerStatusBeforeSendingPrivateMessage() throws Exception {
		Object server = new Object();
		TestRelayServer relay = new TestRelayServer();
		relay.start();
		assertTrue(relay.awaitStarted());
		MinecraftServerRuntime<Object> runtime = new MinecraftServerRuntime<>();
		TestHost host = new TestHost(temporaryDirectory.resolve("player_cache.json"), false,
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		runtime.onServerStarting(server, host);

		try {
			runtime.onServerTick(server, host, 0);
			String startupStatusFrame = relay.awaitMessage(Duration.ofSeconds(5));
			assertNotNull(startupStatusFrame);
			assertEquals("STATUS", BaselineProtocol.parseFrame(startupStatusFrame).type());
			assertTrue(BaselineProtocol.decodeServerStatus(
					BaselineProtocol.parseFrame(startupStatusFrame)).players().isEmpty());

			host.players = List.of(
					new BaselineServerStatus.Player(PLAYER_ID, "Alex"),
					new BaselineServerStatus.Player(
							UUID.fromString("00000000-0000-0000-0000-000000000002"), "Sam"));
			assertEquals(RelayConnection.SendResult.ACCEPTED,
					runtime.sendPrivateMessage(server, PLAYER_ID, "Sam", "Hello after restart"));

			String refreshedStatusFrame = relay.awaitMessage(Duration.ofSeconds(5));
			String privateMessageFrame = relay.awaitMessage(Duration.ofSeconds(5));
			assertNotNull(refreshedStatusFrame);
			assertNotNull(privateMessageFrame);
			assertEquals("STATUS", BaselineProtocol.parseFrame(refreshedStatusFrame).type());
			assertEquals(List.of("Alex", "Sam"), BaselineProtocol.decodeServerStatus(
					BaselineProtocol.parseFrame(refreshedStatusFrame)).players().stream()
						.map(BaselineServerStatus.Player::username).toList());
			assertEquals("PRIVATE_MESSAGE", BaselineProtocol.parseFrame(privateMessageFrame).type());
		} finally {
			runtime.onServerStopping(server, host);
			relay.stop(1_000);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MST-001")
	void sendsStatusWithoutServerTicks() throws Exception {
		Object server = new Object();
		TestRelayServer relay = new TestRelayServer();
		relay.start();
		assertTrue(relay.awaitStarted());
		MinecraftServerRuntime<Object> runtime = new MinecraftServerRuntime<>(50);
		TestHost host = new TestHost(temporaryDirectory.resolve("player_cache.json"), false,
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		host.players = List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex"));
		runtime.onServerStarting(server, host);

		try {
			runtime.onServerStarted(server, host);
			String statusFrame = relay.awaitMessage(Duration.ofSeconds(5));
			assertNotNull(statusFrame);
			assertEquals("STATUS", BaselineProtocol.parseFrame(statusFrame).type());
			assertEquals(List.of("Alex"), BaselineProtocol.decodeServerStatus(
					BaselineProtocol.parseFrame(statusFrame)).players().stream()
						.map(BaselineServerStatus.Player::username).toList());
		} finally {
			runtime.onServerStopping(server, host);
			relay.stop(1_000);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-007")
	void proxiesMentionQueriesAndReturnsCorrelatedResultsToTheRequestingPlayer() throws Exception {
		Object server = new Object();
		TestRelayServer relay = new TestRelayServer();
		relay.start();
		assertTrue(relay.awaitStarted());
		MinecraftServerRuntime<Object> runtime = new MinecraftServerRuntime<>();
		TestHost host = new TestHost(temporaryDirectory.resolve("player_cache.json"), false,
				URI.create("ws://127.0.0.1:" + relay.getPort() + "/baseline"));
		runtime.onServerStarting(server, host);

		try {
			runtime.onServerTick(server, host, 0);
			assertEquals("STATUS", BaselineProtocol.parseFrame(
					relay.awaitMessage(Duration.ofSeconds(5))).type());

			UUID clientRequestId = UUID.fromString("00000000-0000-0000-0000-000000000301");
			runtime.requestMentionSuggestions(server, PLAYER_ID, clientRequestId, "Al");
			BaselineProtocol.Frame queryFrame = BaselineProtocol.parseFrame(
					relay.awaitMessage(Duration.ofSeconds(5)));
			assertEquals("MENTION_QUERY", queryFrame.type());
			assertEquals("Al", BaselineProtocol.decodeMentionQuery(queryFrame).prefix());
			assertTrue(host.mentionSuggestionsDelivered.await(5, TimeUnit.SECONDS));
			assertEquals(PLAYER_ID, host.mentionSuggestionPlayerId);
			assertEquals(new BaselineMentionSuggestions(clientRequestId,
					List.of(new BaselineMentionSuggestion(
							UUID.fromString("00000000-0000-0000-0000-000000000099"), "Alex"))),
				host.deliveredMentionSuggestions);
		} finally {
			runtime.onServerStopping(server, host);
			relay.stop(1_000);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-008")
	void doesNotDeliverMentionSuggestionsWhenRelayIsUnavailable() throws Exception {
		Object server = new Object();
		MinecraftServerRuntime<Object> runtime = new MinecraftServerRuntime<>();
		TestHost host = new TestHost(temporaryDirectory.resolve("player_cache.json"), false);
		runtime.onServerStarting(server, host);

		try {
			runtime.requestMentionSuggestions(server, PLAYER_ID,
					UUID.fromString("00000000-0000-0000-0000-000000000302"), "Al");
			assertFalse(host.mentionSuggestionsDelivered.await(100, TimeUnit.MILLISECONDS));
			assertNull(host.deliveredMentionSuggestions);
		} finally {
			runtime.onServerStopping(server, host);
		}
	}

	private static final class TestHost implements MinecraftServerRuntimeHost<Object> {
		private final Path cachePath;
		private final GameServerConfig config;
		private final CountDownLatch mentionSuggestionsDelivered = new CountDownLatch(1);
		private List<BaselineServerStatus.Player> players = List.of();
		private UUID mentionSuggestionPlayerId;
		private BaselineMentionSuggestions deliveredMentionSuggestions;

		private TestHost(Path cachePath, boolean whitelistEnabled) {
			this(cachePath, whitelistEnabled, URI.create("ws://127.0.0.1:25579/baseline"));
		}

		private TestHost(Path cachePath, boolean whitelistEnabled, URI relayUri) {
			this.cachePath = cachePath;
			config = createConfig(relayUri, whitelistEnabled);
		}

		private static GameServerConfig createConfig(URI relayUri, boolean whitelistEnabled) {
			JsonObject configuration = new JsonObject();
			JsonObject platform = new JsonObject();
			platform.addProperty("id", "minecraft");
			configuration.add("platform", platform);
			JsonObject centralServer = new JsonObject();
			centralServer.addProperty("url", relayUri.toString());
			centralServer.add("access_token", null);
			configuration.add("central_server", centralServer);
			JsonObject thisServer = new JsonObject();
			thisServer.addProperty("id", "survival");
			thisServer.addProperty("display_name", "Survival");
			thisServer.add("profile_picture_url", null);
			thisServer.addProperty("label", "Baseline");
			thisServer.addProperty("color", "#55FFFF");
			configuration.add("this_server", thisServer);
			JsonObject whitelist = new JsonObject();
			whitelist.addProperty("enabled", whitelistEnabled);
			whitelist.add("server_id", null);
			whitelist.addProperty("role_id", "whitelist");
			configuration.add("whitelist", whitelist);
			configuration.add("events", new JsonObject());
			configuration.add("language", new JsonObject());
			return GameServerConfig.fromJson(configuration);
		}

		@Override
		public boolean isBaselineEnabled(Object server) {
			return true;
		}

		@Override
		public GameServerConfig createConfig(Object server) {
			return config;
		}

		@Override
		public Cache createWhitelistCache(Object server, GameServerConfig config) {
			return new Cache(cachePath);
		}

		@Override
		public Logger createLogger() {
			return new Logger() {
				@Override
				public void info(String message) {
				}

				@Override
				public void warn(String message) {
				}

				@Override
				public void warn(String message, Throwable error) {
				}
			};
		}

		@Override
		public void execute(Object server, Runnable task) {
			task.run();
		}

		@Override
		public void kickPlayer(Object server, UUID playerId, String reason) {
		}

		@Override
		public void displayMessage(Object server, GameServerConfig config, BaselineChatMessage message) {
		}

		@Override
		public void refreshNickname(Object server, UUID playerId) {
		}

		@Override
		public void displayEvent(Object server, GameServerConfig config, BaselineEvent event) {
		}

		@Override
		public void deliverPrivateMessage(Object server, BaselinePrivateMessage message) {
		}

		@Override
		public void displayPrivateMessageResult(Object server, BaselinePrivateMessageResult result) {
		}

		@Override
		public void deliverMentionSuggestions(
				Object server, UUID playerId, UUID requestId, List<BaselineMentionSuggestion> suggestions) {
			mentionSuggestionPlayerId = playerId;
			deliveredMentionSuggestions = new BaselineMentionSuggestions(requestId, suggestions);
			mentionSuggestionsDelivered.countDown();
		}

		@Override
		public List<BaselineServerStatus.Player> players(Object server) {
			return players;
		}

		@Override
		public int maxPlayers(Object server) {
			return 20;
		}

		@Override
		public void warn(String message) {
		}
	}
}