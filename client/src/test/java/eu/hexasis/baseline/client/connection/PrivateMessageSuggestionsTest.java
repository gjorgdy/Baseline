package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class PrivateMessageSuggestionsTest {
	private static final UUID FIRST_PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
	private static final UUID SECOND_PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000012");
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

	@Test
	@Tag("TestID=VCS-UT-PM-005")
	void suggestsOnlinePlayersAcrossServersAndRemovesPlayersWhenTheyGoOffline() {
		RelayConnection connection = new RelayConnection(
				new Config(URI.create("ws://127.0.0.1:25579/baseline"), "survival", "Survival",
						null, "Baseline", "#55FFFF", "#55FF55", "#FFAA00", "#FF5555", "#AA55FF",
						null, false),
				TEST_LOGGER, ignored -> { }, ignored -> { }, ignored -> { }, null, ignored -> { });

		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(
				new BaselineOnlinePlayer("creative", FIRST_PLAYER_ID, "Sam"), true)));
		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(
				new BaselineOnlinePlayer("survival-2", SECOND_PLAYER_ID, "Sam"), true)));

		assertEquals(List.of("Sam@creative", "Sam@survival-2"), connection.onlinePlayerSuggestions("Sam"));

		connection.handleServerFrame(BaselineProtocol.parseFrame(BaselineProtocol.encodePlayerPresence(
				new BaselineOnlinePlayer("creative", FIRST_PLAYER_ID, "Sam"), false)));

		assertEquals(List.of("Sam"), connection.onlinePlayerSuggestions("Sam"));
	}
}