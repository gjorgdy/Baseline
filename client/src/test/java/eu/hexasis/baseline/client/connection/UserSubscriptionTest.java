package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.mention.MentionDirectory;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineSyncChunk;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.protocol.BaselineUserUpdate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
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
		MentionDirectory.clear();
	}

	@AfterEach
	void clearCachedStateAfterTest() {
		Registry.clear();
		MentionDirectory.clear();
	}

	@Test
	@Tag("TestID=VCS-UT-SUB-002")
	void cachesSubscribedOnlineProfileAndEvictsItAfterLastPresenceEnds() {
		RelayConnection connection = newConnection(ignored -> { });
		BaselineOnlinePlayer player = new BaselineOnlinePlayer("creative", PLAYER_ID, "Alex");
		BaselineSyncChunk initialSync = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 0, 1, List.of(player), List.of());

		assertTrue(connection.handleSyncSnapshot(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(initialSync))));
		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodeUserUpdate(
				new BaselineUserUpdate(PLAYER_ID, "Alex", "AlexTheGreat", "#336699"))));

		assertEquals("AlexTheGreat", Registry.displayNameFor(PLAYER_ID, "fallback"));
		assertEquals("#336699", Registry.roleColorFor(PLAYER_ID));
		assertEquals("Alex", Registry.originalUsernameFor(PLAYER_ID, "fallback"));

		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(player, false)));

		assertTrue(connection.onlinePlayers().isEmpty());
		assertNull(Registry.nicknameFor(PLAYER_ID));
		assertEquals("#FFFFFF", Registry.roleColorFor(PLAYER_ID));
		assertEquals("fallback", Registry.originalUsernameFor(PLAYER_ID, "fallback"));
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
				"00000000-0000-0000-0000-000000000010", 0, 2, List.of(player), List.of());
		BaselineSyncChunk finalChunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 1, 2, List.of(), List.of());

		assertFalse(connection.handleSyncSnapshot(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(firstChunk))));
		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(player, false)));
		assertTrue(connection.handleSyncSnapshot(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(finalChunk))));

		assertTrue(connection.onlinePlayers().isEmpty());
	}

	private static RelayConnection newConnection(java.util.function.Consumer<BaselineChatMessage> chatHandler) {
		return new RelayConnection(
				new Config(URI.create("ws://127.0.0.1:25579/baseline"), "survival", "Survival",
						null, "Baseline", "#55FFFF", "#55FF55", "#FFAA00", "#FF5555", "#AA55FF",
						null, false),
				TEST_LOGGER, chatHandler, ignored -> { }, ignored -> { });
	}
}