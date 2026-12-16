package eu.hexasis.baseline.server.runtime;

import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.config.LanguageConfig;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ServerRuntimeAdmissionTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-HYT-004")
	void deniesOfflineHytaleLoginWhenWhitelistIsEnabledAndPlayerIsNotCached() {
		ServerRuntime<Object> runtime = new ServerRuntime<>();
		FakeHost host = new FakeHost(temporaryDirectory.resolve("denied-cache.json"), true);
		Object server = new Object();
		runtime.onServerStarting(server, host);

		try {
			assertFalse(runtime.isPlayerAllowedToJoinAsync(PLAYER_ID.toString(), PLAYER_ID).join());
		} finally {
			runtime.onServerStopping(server, host);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-005")
	void permitsOfflineHytaleLoginFromWhitelistCache() throws Exception {
		ServerRuntime<Object> runtime = new ServerRuntime<>();
		FakeHost host = new FakeHost(temporaryDirectory.resolve("allowed-cache.json"), true);
		host.cache.updatePlayer(new BaselinePlayerProfile(PLAYER_ID, "Hytale Player", "#55FFFF"), true);
		Object server = new Object();
		runtime.onServerStarting(server, host);

		try {
			assertTrue(runtime.isPlayerAllowedToJoinAsync(PLAYER_ID.toString(), PLAYER_ID).join());
		} finally {
			runtime.onServerStopping(server, host);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-006")
	void permitsOfflineHytaleLoginWithoutCacheWhenWhitelistIsDisabled() {
		ServerRuntime<Object> runtime = new ServerRuntime<>();
		FakeHost host = new FakeHost(temporaryDirectory.resolve("disabled-cache.json"), false);
		Object server = new Object();
		runtime.onServerStarting(server, host);

		try {
			assertTrue(runtime.isPlayerAllowedToJoinAsync(PLAYER_ID.toString(), PLAYER_ID).join());
		} finally {
			runtime.onServerStopping(server, host);
		}
	}

	private static final class FakeHost implements ServerRuntimeHost<Object> {
		private final Config config;
		private final Cache cache;

		private FakeHost(Path cachePath, boolean whitelistEnabled) {
			config = new Config(URI.create("ws://127.0.0.1:8080/baseline"), "hytale-server", "Hytale Server",
					null, "H", "#55FFFF", "#55FF55", "#FF5555", "#FF5555", "#AAAAAA",
					null, whitelistEnabled, null, "whitelist", LanguageConfig.defaults(), "hytale");
			cache = new Cache(cachePath);
		}

		@Override
		public boolean isBaselineEnabled(Object server) {
			return true;
		}

		@Override
		public Config createConfig(Object server) {
			return config;
		}

		@Override
		public Cache createWhitelistCache(Object server, Config config) {
			return cache;
		}

		@Override
		public Logger createLogger() {
			return new Logger() {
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
		}

		@Override
		public void execute(Object server, Runnable task) {
			task.run();
		}

		@Override
		public void kickPlayer(Object server, UUID playerId, String reason) {
		}

		@Override
		public void displayMessage(Object server, Config config, BaselineChatMessage message) {
		}

		@Override
		public void refreshNickname(Object server, UUID playerId) {
		}

		@Override
		public void displayEvent(Object server, Config config, BaselineEvent event) {
		}

		@Override
		public void deliverPrivateMessage(Object server, BaselinePrivateMessage message) {
		}

		@Override
		public void displayPrivateMessageResult(Object server, BaselinePrivateMessageResult result) {
		}

		@Override
		public void deliverMentionSuggestions(
				Object server, UUID playerId, UUID requestId, List<BaselineMentionSuggestion> suggestions) {
		}

		@Override
		public List<BaselineServerStatus.Player> players(Object server) {
			return List.of();
		}

		@Override
		public int maxPlayers(Object server) {
			return 100;
		}

		@Override
		public void warn(String message) {
		}
	}
}