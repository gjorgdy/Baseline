package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class BaselineMessageHistoryTest {
	@Test
	@Tag("TestID=VCS-UT-MSG-001")
	void keepsTheNewestFiftyChatMessagesAndEventsInArrivalOrder() {
		BaselineMessageHistory history = new BaselineMessageHistory();
		BaselineUser user = new BaselineUser(UUID.randomUUID(), "Player", Map.of());

		for (int index = 0; index < BaselineMessageHistory.MAX_MESSAGES + 1; index++) {
			if (index % 2 == 0) {
				history.add(new BaselineChatMessage(
						"minecraft", "Minecraft", "baseline/global", user, "chat-" + index));
			} else {
				history.add(new BaselineEvent(
						"minecraft", "Minecraft", "baseline/global", 0x55AA55,
						"event-" + index, null, null, "event content", null));
			}
		}

		List<BaselineProtocol.Frame> snapshot = history.snapshot();
		assertEquals(BaselineMessageHistory.MAX_MESSAGES, snapshot.size());
		assertEquals("EVENT", snapshot.getFirst().type());
		assertEquals("event-1", BaselineProtocol.decodeEvent(snapshot.getFirst()).title());
		assertEquals("CHAT", snapshot.getLast().type());
		assertEquals("chat-50", BaselineProtocol.decodeChat(snapshot.getLast()).message());
	}
}