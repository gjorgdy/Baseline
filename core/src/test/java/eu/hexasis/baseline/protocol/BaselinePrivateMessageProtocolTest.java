package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class BaselinePrivateMessageProtocolTest {
	private static final UUID SENDER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final UUID RECIPIENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

	@Test
	@Tag("TestID=VCS-UT-PM-005")
	void roundTripsPrivateMessageSourceServerName() {
		BaselinePrivateMessage message = new BaselinePrivateMessage(
				SENDER_ID, "Alex", RECIPIENT_ID, "Sam", "Hello", "Survival");

		assertEquals(message, BaselineProtocol.decodePrivateMessage(
				BaselineProtocol.parseFrame(BaselineProtocol.encodePrivateMessage(message))));
	}

	@Test
	@Tag("TestID=VCS-UT-PM-006")
	void decodesPrivateMessageWithoutOptionalSourceServerName() {
		BaselinePrivateMessage message = BaselineProtocol.decodePrivateMessage(BaselineProtocol.parseFrame(
				BaselineProtocol.frame("PRIVATE_MESSAGE_DELIVER", Map.of(
						"sender_uuid", SENDER_ID.toString(),
						"sender_name", "Alex",
						"recipient_uuid", RECIPIENT_ID.toString(),
						"recipient_name", "Sam",
						"message", "Hello"))));

		assertNull(message.sourceServerName());
	}

	@Test
	@Tag("TestID=VCS-UT-PM-007")
	void roundTripsPrivateMessageResultMetadata() {
		BaselinePrivateMessageResult result = new BaselinePrivateMessageResult(
				SENDER_ID, RECIPIENT_ID, "Sam", "Hello", "Survival", "sent", "Private message sent to Sam.");

		assertEquals(result, BaselineProtocol.decodePrivateMessageResult(
				BaselineProtocol.parseFrame(BaselineProtocol.encodePrivateMessageResult(result))));
	}

	@Test
	@Tag("TestID=VCS-UT-PM-008")
	void decodesPrivateMessageResultWithoutOptionalMetadata() {
		BaselinePrivateMessageResult result = BaselineProtocol.decodePrivateMessageResult(BaselineProtocol.parseFrame(
				BaselineProtocol.frame("PRIVATE_MESSAGE_RESULT", Map.of(
						"sender_uuid", SENDER_ID.toString(),
						"status", "unavailable",
						"message", "That player is not online."))));

		assertNull(result.recipientId());
		assertNull(result.recipientName());
		assertNull(result.privateMessage());
		assertNull(result.sourceServerName());
	}
}