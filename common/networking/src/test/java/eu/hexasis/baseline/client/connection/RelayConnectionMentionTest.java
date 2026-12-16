package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.logging.Logger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertThrows;

final class RelayConnectionMentionTest {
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
	@Tag("TestID=VCS-UT-MEN-009")
	void failsMentionQueriesWhenTheRelayIsUnavailable() {
		RelayConnection connection = new RelayConnection(config(), TEST_LOGGER, ignored -> { });

		assertThrows(ExecutionException.class,
				() -> connection.requestMentionSuggestions("Al").get(1, TimeUnit.SECONDS));
	}

	@Test
	@Tag("TestID=VCS-UT-MEN-010")
	void rejectsInvalidMentionPrefixesWithoutSendingARequest() {
		RelayConnection connection = new RelayConnection(config(), TEST_LOGGER, ignored -> { });

		assertThrows(ExecutionException.class,
				() -> connection.requestMentionSuggestions("x".repeat(129)).get(1, TimeUnit.SECONDS));
	}

	private static Config config() {
		return new Config(URI.create("ws://127.0.0.1:25579/baseline"),
				"survival", "Survival", null, "Baseline", "#55FFFF", "#55FF55", "#FFAA00",
				"#FF5555", "#AA55FF", null, false);
	}
}