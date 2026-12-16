package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselinePlayerLoginProtocolTest {
	private static final UUID REQUEST_ID = UUID.fromString("00000000-0000-0000-0000-000000000101");
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000102");

	@Test
	@Tag("TestID=VCS-UT-WLS-004")
	void roundTripsLoginChecksAndWhitelistProfileSnapshots() {
		BaselinePlayerLoginRequest request = new BaselinePlayerLoginRequest(REQUEST_ID, PLAYER_ID, "Alex");
		var requestFrame = BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerLoginRequest(request));
		assertEquals("PLAYER_LOGIN_CHECK", requestFrame.type());
		assertFalse(requestFrame.data().has("whitelisted"));
		assertFalse(requestFrame.data().has("roles"));
		assertEquals(request, BaselineProtocol.decodePlayerLoginRequest(requestFrame));

		BaselinePlayerLoginResult result = new BaselinePlayerLoginResult(
				REQUEST_ID, PLAYER_ID, "Alex", "AlexTheGreat", "#336699", true,
				List.of(new BaselineRole("survival", "member"), new BaselineRole(null, "trusted")));
		var resultFrame = BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerLoginResult(result));
		assertEquals("PLAYER_LOGIN_RESULT", resultFrame.type());
		assertTrue(resultFrame.data().has("whitelisted"));
		assertTrue(resultFrame.data().has("roles"));
		assertEquals(result, BaselineProtocol.decodePlayerLoginResult(resultFrame));

		BaselineWhitelistSnapshot snapshot = new BaselineWhitelistSnapshot(
				"survival", REQUEST_ID.toString(), 0, 1,
				List.of(new BaselinePlayerProfile(PLAYER_ID, "AlexTheGreat", "#336699")));
		assertEquals(snapshot, BaselineProtocol.decodeWhitelistSnapshot(BaselineProtocol.parseFrame(
				BaselineProtocol.encodeWhitelistSnapshot(snapshot))));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-012")
	void rejectsMalformedLoginAndWhitelistProfileData() {
		BaselinePlayerLoginRequest invalidRequest = new BaselinePlayerLoginRequest(REQUEST_ID, PLAYER_ID, " ");
		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.encodePlayerLoginRequest(invalidRequest));
		BaselinePlayerLoginResult invalidResult = new BaselinePlayerLoginResult(
				REQUEST_ID, PLAYER_ID, "Alex", null, "blue", true, List.of());
		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.encodePlayerLoginResult(invalidResult));

		BaselineWhitelistSnapshot invalidSnapshot = new BaselineWhitelistSnapshot(
				"survival", REQUEST_ID.toString(), 0, 1,
				List.of(new BaselinePlayerProfile(PLAYER_ID, null, "blue")));
		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.encodeWhitelistSnapshot(invalidSnapshot));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-013")
	void maximumWhitelistChunkFitsWithinMaximumFrameLength() {
		List<BaselinePlayerProfile> profiles = java.util.stream.IntStream.range(0,
				BaselineProtocol.WHITELIST_SYNC_CHUNK_SIZE)
				.mapToObj(index -> new BaselinePlayerProfile(
						new UUID(0, index + 1), "\"".repeat(128), "#FFFFFF"))
				.toList();
		BaselineWhitelistSnapshot snapshot = new BaselineWhitelistSnapshot(
				"survival", REQUEST_ID.toString(), 0, 1, profiles);

		String frame = BaselineProtocol.encodeWhitelistSnapshot(snapshot);

		assertTrue(frame.length() <= BaselineProtocol.MAX_FRAME_LENGTH);
	}
}