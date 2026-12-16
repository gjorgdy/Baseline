package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineUserSubscriptionProtocolTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Test
	@Tag("TestID=VCS-UT-SYNC-001")
	void roundTripsOnlinePlayerSyncChunkAndOmitsLegacyMentionField() {
		BaselineSyncChunk chunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010",
				0,
				1,
				List.of(new BaselineOnlinePlayer("survival", PLAYER_ID, "Alex")));
		var encoded = BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(chunk));

		assertFalse(encoded.data().has("mention_users"));
		assertEquals(chunk, BaselineProtocol.decodeSyncChunk(encoded));
	}

	@Test
	@Tag("TestID=VCS-UT-SYNC-004")
	void keepsInitialSnapshotChunksSeparateFromPresenceDeltas() {
		BaselineOnlinePlayer player = new BaselineOnlinePlayer("survival", PLAYER_ID, "Alex");
		BaselineSyncChunk chunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 0, 1, List.of(player));
		var snapshotFrame = BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(chunk));
		var presenceFrame = BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(player, false));

		assertEquals("SYNC", snapshotFrame.type());
		assertEquals("PLAYER_PRESENCE", presenceFrame.type());
		assertEquals(List.of(player), BaselineProtocol.decodeSyncChunk(snapshotFrame).onlinePlayers());
		assertEquals(new BaselinePlayerPresence(player, false), BaselineProtocol.decodePlayerPresence(presenceFrame));
	}

	@Test
	@Tag("TestID=VCS-UT-SYNC-002")
	void roundTripsUserSubscriptionsAndUpdatesAndRejectsInvalidChunkIndexes() {
		var subscribeFrame = BaselineProtocol.parseFrame(
				BaselineProtocol.encodeUserSubscription("USER_SUBSCRIBE", PLAYER_ID));
		assertEquals(new BaselineUserSubscription("minecraft", PLAYER_ID),
				BaselineProtocol.decodeUserSubscription(subscribeFrame));

		BaselineUserUpdate update = new BaselineUserUpdate(
				PLAYER_ID, "Alex", "AlexTheGreat", "#336699",
				List.of(new BaselineRole("survival", "member"), new BaselineRole(null, "trusted")));
		assertEquals(update, BaselineProtocol.decodeUserUpdate(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeUserUpdate(update))));

		BaselineSyncChunk invalidChunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 1, 1, List.of());
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.encodeSyncChunk(invalidChunk));
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-001")
	void roundTripsHytalePlatformForPresenceAndProfileSubscriptions() {
		BaselineOnlinePlayer player = new BaselineOnlinePlayer("hytale-world", PLAYER_ID, "Alex", "hytale");
		var presence = BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(player, true));
		var subscription = BaselineProtocol.parseFrame(
				BaselineProtocol.encodeUserSubscription("USER_SUBSCRIBE", PLAYER_ID, "hytale"));
		BaselinePlayerLoginRequest loginRequest = new BaselinePlayerLoginRequest(
				UUID.randomUUID(), PLAYER_ID, PLAYER_ID.toString(), "hytale");

		assertEquals(player, BaselineProtocol.decodePlayerPresence(presence).player());
		assertEquals(new BaselineUserSubscription("hytale", PLAYER_ID),
				BaselineProtocol.decodeUserSubscription(subscription));
		assertEquals(loginRequest, BaselineProtocol.decodePlayerLoginRequest(
				BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerLoginRequest(loginRequest))));
	}

	@Test
	@Tag("TestID=VCS-UT-SYNC-003")
	void rejectsThePreviousWireProtocolVersion() {
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.parseFrame(
				"{\"version\":5,\"type\":\"QUIT\",\"data\":{}}"));
	}

	@Test
	@Tag("TestID=VCS-UT-ROL-001")
	void rejectsInvalidRoleScopes() {
		BaselineUserUpdate update = new BaselineUserUpdate(
				PLAYER_ID, "Alex", "AlexTheGreat", "#336699", List.of(new BaselineRole("Survival", "member")));

		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.encodeUserUpdate(update));
	}
}