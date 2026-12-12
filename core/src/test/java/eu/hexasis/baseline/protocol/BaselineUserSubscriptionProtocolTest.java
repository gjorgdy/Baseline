package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineUserSubscriptionProtocolTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Test
	@Tag("TestID=VCS-UT-SYNC-001")
	void roundTripsCombinedSyncChunk() {
		BaselineSyncChunk chunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010",
				0,
				1,
				List.of(new BaselineOnlinePlayer("survival", PLAYER_ID, "Alex")),
				List.of(new BaselineUser(PLAYER_ID, "Alex", Map.of("discord", "123456789"))));

		assertEquals(chunk, BaselineProtocol.decodeSyncChunk(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeSyncChunk(chunk))));
	}

	@Test
	@Tag("TestID=VCS-UT-SYNC-002")
	void roundTripsUserSubscriptionsAndUpdatesAndRejectsInvalidChunkIndexes() {
		var subscribeFrame = BaselineProtocol.parseFrame(
				BaselineProtocol.encodeUserSubscription("USER_SUBSCRIBE", PLAYER_ID));
		assertEquals(PLAYER_ID, BaselineProtocol.decodeUserSubscription(subscribeFrame));

		BaselineUserUpdate update = new BaselineUserUpdate(
				PLAYER_ID, "Alex", "AlexTheGreat", "#336699",
				List.of(new BaselineRole("survival", "member"), new BaselineRole(null, "trusted")));
		assertEquals(update, BaselineProtocol.decodeUserUpdate(
				BaselineProtocol.parseFrame(BaselineProtocol.encodeUserUpdate(update))));

		BaselineSyncChunk invalidChunk = new BaselineSyncChunk(
				"00000000-0000-0000-0000-000000000010", 1, 1, List.of(), List.of());
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.encodeSyncChunk(invalidChunk));
	}

	@Test
	@Tag("TestID=VCS-UT-SYNC-003")
	void rejectsThePreviousWireProtocolVersion() {
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.parseFrame(
				"{\"version\":3,\"type\":\"QUIT\",\"data\":{},\"timestamp\":0}"));
	}

	@Test
	@Tag("TestID=VCS-UT-ROL-001")
	void rejectsInvalidRoleScopes() {
		BaselineUserUpdate update = new BaselineUserUpdate(
				PLAYER_ID, "Alex", "AlexTheGreat", "#336699", List.of(new BaselineRole("Survival", "member")));

		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.encodeUserUpdate(update));
	}
}