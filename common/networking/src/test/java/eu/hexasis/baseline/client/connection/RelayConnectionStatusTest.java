package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.client.config.ClientConfigTestFixtures;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RelayConnectionStatusTest {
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

	@Test
	@Tag("TestID=VCS-UT-CON-001")
	void publishesLatestPlayerStatusWhenRelayConnectionBecomesReady() throws Exception {
		TestRelayServer relay = new TestRelayServer();
		RelayConnection connection = null;
		try {
			relay.start();
			assertTrue(relay.awaitStarted());
			var config = ClientConfigTestFixtures.forServer("survival", "Survival",
					"ws://127.0.0.1:" + relay.getPort() + "/baseline");
			connection = new RelayConnection(config, TEST_LOGGER, ignored -> { });
			BaselineServerStatus.Player player = new BaselineServerStatus.Player(PLAYER_ID, "Alex");
			long serverStartedAtMillis = 1_700_000_000_000L;

			assertEquals(RelayConnection.SendResult.NOT_CONNECTED,
					connection.sendStatus(10, serverStartedAtMillis, 20, List.of(player)));
			connection.start();

			String statusFrame = relay.awaitMessage(Duration.ofSeconds(5));
			assertNotNull(statusFrame, "The relay did not receive a status after the connection became ready.");
			BaselineServerStatus status = BaselineProtocol.decodeServerStatus(
					BaselineProtocol.parseFrame(statusFrame));
			assertEquals("survival", status.serverId());
			assertEquals(serverStartedAtMillis, status.serverStartedAtMillis());
			assertEquals(List.of(player), status.players());
		} finally {
			if (connection != null) {
				connection.stop();
			}
			relay.stop(1_000);
		}
	}
}