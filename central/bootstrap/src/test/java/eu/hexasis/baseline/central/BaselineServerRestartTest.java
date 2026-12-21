package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineServerRestartTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-RST-001")
	void restartRequestStopsRuntimeAndSignalsMainLoop() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("restart.sqlite"))) {
			ChatScopeConfiguration chatScopes = new ChatScopeConfiguration("baseline", "general");
			Configuration discordConfiguration = new Configuration(false, null, null, Set.of(), null, null);
			CentralRuntimeServices runtimeServices = new CentralRuntimeServices(
					server -> new CentralConsole(accounts, chatScopes, server::broadcastConsoleFrame,
							server::connectedServerNames, server::hasChatAudience),
					accountService -> new PlayerGeolocationService(accountService,
							new IpGeolocationClient(HttpClient.newHttpClient())),
					(server, playerIpAddressListener) -> new RelaySocketServer(
							new InetSocketAddress("127.0.0.1", 0), WebSocketPath.DEFAULT_PATH,
							CentralSettings.DEFAULT_SERVER_ID, chatScopes, accounts,
							server::discordIntegration, playerIpAddressListener),
					(server, relay) -> null,
					server -> null);
			BaselineServer server = new BaselineServer(
					"127.0.0.1", 0, "127.0.0.1", 0, chatScopes, accounts,
					WebSocketPath.DEFAULT_PATH, discordConfiguration, false, false, runtimeServices);
			AtomicBoolean restartResult = new AtomicBoolean();
			AtomicReference<Throwable> failure = new AtomicReference<>();
			Thread thread = new Thread(() -> {
				try {
					restartResult.set(server.run());
				} catch (Throwable throwable) {
					failure.set(throwable);
				}
			}, "baseline-restart-test");
			thread.start();
			try {
				long startupDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
				while (!server.isReady() && thread.isAlive() && System.nanoTime() < startupDeadline) {
					Thread.sleep(10);
				}
				assertTrue(server.isReady(), "Central did not become ready in time");

				server.requestRestart();
				thread.join(Duration.ofSeconds(5));

				assertFalse(thread.isAlive(), "Central did not stop after a restart request");
				assertNull(failure.get());
				assertTrue(restartResult.get(), "Central did not signal the restart loop");
			} finally {
				if (thread.isAlive()) {
					server.requestRestart();
					thread.interrupt();
					thread.join(Duration.ofSeconds(5));
				}
			}
		}
	}
}