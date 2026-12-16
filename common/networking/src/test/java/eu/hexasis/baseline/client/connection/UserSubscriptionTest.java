package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginResult;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineRole;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineSyncChunk;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.protocol.BaselineUserUpdate;
import eu.hexasis.baseline.protocol.BaselineWhitelistSnapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UserSubscriptionTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID SNAPSHOT_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

	@TempDir
	Path temporaryDirectory;
	private static final Logger TEST_LOGGER = new Logger() {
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

	@BeforeEach
	void clearCachedState() {
		Registry.clear();
	}

	@AfterEach
	void clearCachedStateAfterTest() {
		Registry.clear();
	}

	@Test
	@Tag("TestID=VCS-UT-SUB-002")
	void cachesSubscribedOnlineProfileAndEvictsItAfterLastPresenceEnds() {
		RelayConnection connection = newConnection(ignored -> { });
		BaselineOnlinePlayer player = new BaselineOnlinePlayer("creative", PLAYER_ID, "Alex");
		BaselineSyncChunk initialSync = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 0, 1, List.of(player));

		assertTrue(connection.handleSyncSnapshot(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(initialSync))));
		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodeUserUpdate(
				new BaselineUserUpdate(PLAYER_ID, "Alex", "AlexTheGreat", "#336699",
						List.of(new BaselineRole("creative", "member"))))));

		assertEquals("AlexTheGreat", Registry.displayNameFor(PLAYER_ID, "fallback"));
		assertEquals("#336699", Registry.roleColorFor(PLAYER_ID));
		assertEquals("Alex", Registry.originalUsernameFor(PLAYER_ID, "fallback"));
		assertEquals(List.of(new BaselineRole("creative", "member")), Registry.rolesFor(PLAYER_ID));

		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(player, false)));

		assertTrue(connection.onlinePlayers().isEmpty());
		assertNull(Registry.nicknameFor(PLAYER_ID));
		assertEquals("#FFFFFF", Registry.roleColorFor(PLAYER_ID));
		assertEquals("fallback", Registry.originalUsernameFor(PLAYER_ID, "fallback"));
		assertTrue(Registry.rolesFor(PLAYER_ID).isEmpty());
	}

	@Test
	@Tag("TestID=VCS-UT-SUB-003")
	void chatPayloadIsDeliveredWithoutChangingTheIdentityCache() {
		AtomicReference<BaselineChatMessage> receivedMessage = new AtomicReference<>();
		RelayConnection connection = newConnection(receivedMessage::set);
		BaselineUser user = new BaselineUser(PLAYER_ID, "PayloadNickname",
				Map.of("minecraft", PLAYER_ID.toString()), "#778899");
		BaselineChatMessage message = new BaselineChatMessage(
				"creative", "Creative", "baseline/general", user, "Hello", "Minecraft", null);

		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodeChat(message)));

		assertEquals(message, receivedMessage.get());
		assertNull(Registry.nicknameFor(PLAYER_ID));
		assertEquals("#FFFFFF", Registry.roleColorFor(PLAYER_ID));
		assertEquals(Set.of(), Registry.snapshot().keySet());
	}

	@Test
	@Tag("TestID=VCS-UT-SUB-004")
	void appliesPresenceChangesThatArriveDuringChunkedInitialSync() {
		RelayConnection connection = newConnection(ignored -> { });
		BaselineOnlinePlayer player = new BaselineOnlinePlayer("creative", PLAYER_ID, "Alex");
		BaselineSyncChunk firstChunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 0, 2, List.of(player));
		BaselineSyncChunk finalChunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 1, 2, List.of());

		assertFalse(connection.handleSyncSnapshot(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(firstChunk))));
		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(player, false)));
		assertTrue(connection.handleSyncSnapshot(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(finalChunk))));

		assertTrue(connection.onlinePlayers().isEmpty());
	}

	@Test
	@Tag("TestID=VCS-UT-SUB-005")
	void appliesLateLoginProfileAfterItsWaiterHasTimedOut() {
		AtomicReference<UUID> refreshedPlayerId = new AtomicReference<>();
		RelayConnection connection = newConnection(ignored -> { }, refreshedPlayerId::set);
		BaselinePlayerLoginResult result = new BaselinePlayerLoginResult(
				UUID.fromString("00000000-0000-0000-0000-000000000020"), PLAYER_ID,
				"Alex", "AlexTheGreat", "#336699", true,
				List.of(new BaselineRole("creative", "member")));

		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodePlayerLoginResult(result)));

		assertEquals("AlexTheGreat", Registry.displayNameFor(PLAYER_ID, "fallback"));
		assertEquals("#336699", Registry.roleColorFor(PLAYER_ID));
		assertEquals("Alex", Registry.originalUsernameFor(PLAYER_ID, "fallback"));
		assertEquals(List.of(new BaselineRole("creative", "member")), Registry.rolesFor(PLAYER_ID));
		assertEquals(PLAYER_ID, refreshedPlayerId.get());
	}

	@Test
	@Tag("TestID=VCS-UT-LGN-005")
	void preservesFreshLoginProfileWhenAnOfflinePresenceArrivesLate() {
		RelayConnection connection = newConnection(ignored -> { });
		BaselinePlayerLoginResult result = new BaselinePlayerLoginResult(
				UUID.fromString("00000000-0000-0000-0000-000000000020"), PLAYER_ID,
				"Alex", "AlexTheGreat", "#336699", true,
				List.of(new BaselineRole("creative", "member")));
		BaselineOnlinePlayer player = new BaselineOnlinePlayer("creative", PLAYER_ID, "Alex");

		connection.beginLocalPlayerLogin(PLAYER_ID);
		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodePlayerLoginResult(result)));
		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodePlayerPresence(player, false)));

		assertEquals("AlexTheGreat", Registry.nicknameFor(PLAYER_ID));
		assertEquals("#336699", Registry.roleColorFor(PLAYER_ID));

		connection.sendStatus(10, 20, List.of(new BaselineServerStatus.Player(PLAYER_ID, "Alex")));
		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodePlayerPresence(player, false)));
		assertEquals("AlexTheGreat", Registry.nicknameFor(PLAYER_ID));

		connection.sendStatus(10, 20, List.of());
		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodePlayerPresence(player, false)));
		assertNull(Registry.nicknameFor(PLAYER_ID));
	}

	@Test
	@Tag("TestID=VCS-UT-LGN-006")
	void keepsLoginProfileWhenOfflinePresenceArrivesBeforeAdmissionResumes() {
		RelayConnection connection = newConnection(ignored -> { });
		BaselinePlayerLoginResult result = new BaselinePlayerLoginResult(
				UUID.fromString("00000000-0000-0000-0000-000000000020"), PLAYER_ID,
				"Alex", "AlexTheGreat", "#336699", true,
				List.of(new BaselineRole("creative", "member")));
		BaselineOnlinePlayer player = new BaselineOnlinePlayer("creative", PLAYER_ID, "Alex");

		connection.beginLocalPlayerLogin(PLAYER_ID);
		connection.sendStatus(10, 20, List.of());
		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodePlayerLoginResult(result)));
		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodePlayerPresence(player, false)));

		assertEquals("AlexTheGreat", Registry.nicknameFor(PLAYER_ID));
		assertEquals("#336699", Registry.roleColorFor(PLAYER_ID));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-011")
	void whitelistSnapshotReplacesPlayerCacheAndNotifiesRevokedPlayers() throws Exception {
		Cache cache = new Cache(temporaryDirectory.resolve("player_cache.json"));
		cache.replacePlayers(List.of(new BaselinePlayerProfile(PLAYER_ID, "OldNickname", "#112233")));
		AtomicReference<Set<UUID>> revokedPlayers = new AtomicReference<>(Set.of());
		RelayConnection connection = new RelayConnection(
				new Config(URI.create("ws://127.0.0.1:25579/baseline"), "survival", "Survival",
						null, "Baseline", "#55FFFF", "#55FF55", "#FFAA00", "#FF5555", "#AA55FF",
						"server-token", true),
				TEST_LOGGER, ignored -> { }, ignored -> { }, ignored -> { }, cache,
				ignored -> { }, ignored -> { }, revokedPlayers::set);
		BaselineWhitelistSnapshot snapshot = new BaselineWhitelistSnapshot(
				"survival", SNAPSHOT_ID.toString(), 0, 1, List.of());

		connection.handleServerFrame(BaselineProtocol.parseFrame(
				BaselineProtocol.encodeWhitelistSnapshot(snapshot)));

		assertFalse(cache.allows(PLAYER_ID));
		assertNull(cache.player(PLAYER_ID));
		assertEquals(Set.of(PLAYER_ID), revokedPlayers.get());
	}

	private static RelayConnection newConnection(java.util.function.Consumer<BaselineChatMessage> chatHandler) {
		return newConnection(chatHandler, ignored -> { });
	}

	private static RelayConnection newConnection(
			java.util.function.Consumer<BaselineChatMessage> chatHandler,
			java.util.function.Consumer<UUID> nicknameUpdateHandler) {
		return new RelayConnection(
				new Config(URI.create("ws://127.0.0.1:25579/baseline"), "survival", "Survival",
						null, "Baseline", "#55FFFF", "#55FF55", "#FFAA00", "#FF5555", "#AA55FF",
						null, false),
				TEST_LOGGER, chatHandler, nicknameUpdateHandler, ignored -> { });
	}
}