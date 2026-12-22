package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.client.config.ClientConfigTestFixtures;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class RelayConnectionProtocolTest {
	@Test
	@Tag("TestID=VCS-UT-CON-002")
	void reportsTheReceivedProtocolVersionWhenTheRelayIsIncompatible() throws Exception {
		TestRelayServer relay = new TestRelayServer(BaselineProtocol.VERSION - 1);
		CountDownLatch warningLogged = new CountDownLatch(1);
		AtomicReference<String> warning = new AtomicReference<>();
		Logger logger = new Logger() {
			@Override
			public void info(String message) {
			}

			@Override
			public void warn(String message) {
				warning.set(message);
				warningLogged.countDown();
			}

			@Override
			public void warn(String message, Throwable error) {
				warn(message);
			}
		};
		RelayConnection connection = null;
		try {
			relay.start();
			assertTrue(relay.awaitStarted());
			var config = ClientConfigTestFixtures.forServer("survival", "Survival",
					"ws://127.0.0.1:" + relay.getPort() + "/baseline");
			connection = new RelayConnection(config, logger, ignored -> { });
			connection.start();

			assertTrue(warningLogged.await(Duration.ofSeconds(5).toMillis(), TimeUnit.MILLISECONDS));
			assertTrue(warning.get().contains("expected " + BaselineProtocol.VERSION
					+ ", received " + (BaselineProtocol.VERSION - 1)), warning.get());
		} finally {
			if (connection != null) {
				connection.stop();
			}
			relay.stop(1_000);
		}
	}
}