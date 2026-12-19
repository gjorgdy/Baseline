package eu.hexasis.baseline.hytale;

import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import eu.hexasis.baseline.client.config.LanguageConfig;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.server.config.GameServerConfig;
import eu.hexasis.baseline.server.config.GameServerConfigDefaults;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class HytaleServerRuntimeHost implements eu.hexasis.baseline.server.runtime.ServerRuntimeHost<HytaleServer> {
	private static final int DEFAULT_MAX_PLAYERS = 100;

	private final BaselineHytalePlugin plugin;
	private final ConcurrentHashMap<UUID, PlayerRef> players = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<UUID, World> playerWorlds = new ConcurrentHashMap<>();
	private final HytalePlayerSessionTracker playerSessionTracker = new HytalePlayerSessionTracker();

	HytaleServerRuntimeHost(BaselineHytalePlugin plugin) {
		this.plugin = plugin;
	}

	void playerConnected(PlayerRef player, World world) {
		playerSessionTracker.markConnected(player.getUuid());
		players.put(player.getUuid(), player);
		playerWorlds.put(player.getUuid(), world);
	}

	boolean playerEnteredWorld(UUID playerId, World world) {
		World previousWorld = playerWorlds.put(playerId, world);
		return previousWorld != null && !previousWorld.getName().equals(world.getName());
	}

	boolean playerDisconnected(UUID playerId) {
		boolean wasConnected = playerSessionTracker.markDisconnected(playerId);
		players.remove(playerId);
		playerWorlds.remove(playerId);
		return wasConnected;
	}

	@Override
	public boolean isBaselineEnabled(HytaleServer server) {
		return true;
	}

	@Override
	public GameServerConfig createConfig(HytaleServer server) {
		Path configFile = plugin.getDataDirectory().resolve("config.json5");
		try {
			GameServerConfigDefaults defaults = new GameServerConfigDefaults()
					.registerEvent("join_color", "#55FF55")
					.registerEvent("leave_color", "#FF5555")
					.registerEvent("death_color", "#AA0000")
					.registerEvent("dimension_changed_color", "#1780f8")
					.registerLanguageMessage("whitelist_login_denied",
							LanguageConfig.defaults().whitelistLoginDenied())
					.registerLanguageMessage("whitelist_access_revoked",
							LanguageConfig.defaults().whitelistAccessRevoked())
					.registerLanguageMessage("baseline_busy", LanguageConfig.defaults().baselineBusy())
					.registerCategory("dimensions", Map.of(
							"default", "Orbis",
							"*forgotten-temple*", "The Forgotten Temple"));
			GameServerConfig config = GameServerConfig.loadOrCreate(
					configFile, "hytale-server", "Hytale Server", "H", "#121b25", "hytale", defaults);
			if (!config.platformId().equals("hytale")) {
				throw new IllegalStateException("Hytale server configuration platform must be hytale");
			}
			return config;
		} catch (IOException e) {
			throw new IllegalStateException("Could not load the Hytale Baseline configuration.", e);
		}
	}

	@Override
	public Cache createWhitelistCache(HytaleServer server, GameServerConfig config) {
		return new Cache(plugin.getDataDirectory().resolve("player_cache.json"));
	}

	@Override
	public Logger createLogger() {
		return new Logger() {
			@Override
			public void info(String message) {
				plugin.getLogger().atInfo().log("%s", message);
			}

			@Override
			public void warn(String message) {
				plugin.getLogger().atWarning().log("%s", message);
			}

			@Override
			public void warn(String message, Throwable error) {
				plugin.getLogger().atWarning().withCause(error).log("%s", message);
			}
		};
	}

	@Override
	public void execute(HytaleServer server, Runnable task) {
		World world = playerWorlds.values().stream().findFirst().orElse(null);
		if (world == null) {
			task.run();
		} else {
			world.execute(task);
		}
	}

	@Override
	public void kickPlayer(HytaleServer server, UUID playerId, String reason) {
		PlayerRef player = players.get(playerId);
		if (player == null) {
			return;
		}
		executeForPlayer(playerId, () -> player.getPacketHandler().disconnect(Message.raw(reason)));
	}

	@Override
	public void displayMessage(HytaleServer server, GameServerConfig config, BaselineChatMessage message) {
		broadcast(HytaleChatFormatter.format(config, message, plugin.connection()));
	}

	@Override
	public void refreshNickname(HytaleServer server, UUID playerId) {
	}

	@Override
	public void displayEvent(HytaleServer server, GameServerConfig config, BaselineEvent event) {
		String title = event.title() == null ? "Baseline event" : event.title();
		String content = event.content() == null ? "" : event.content();
		broadcast(Message.raw(content.isBlank() ? title : title + ": " + content));
	}

	@Override
	public void deliverPrivateMessage(HytaleServer server, BaselinePrivateMessage message) {
	}

	@Override
	public void displayPrivateMessageResult(HytaleServer server, BaselinePrivateMessageResult result) {
	}

	@Override
	public void deliverMentionSuggestions(
			HytaleServer server, UUID playerId, UUID requestId, List<BaselineMentionSuggestion> suggestions) {
	}

	@Override
	public List<BaselineServerStatus.Player> players(HytaleServer server) {
		return players.values().stream()
				.map(player -> new BaselineServerStatus.Player(player.getUuid(), player.getUsername()))
				.toList();
	}

	@Override
	public int maxPlayers(HytaleServer server) {
		return Math.max(DEFAULT_MAX_PLAYERS, players.size());
	}

	@Override
	public boolean supportsImageUploads(HytaleServer server) {
		return false;
	}

	@Override
	public void warn(String message) {
		plugin.getLogger().atWarning().log("%s", message);
	}

	private void broadcast(Message message) {
		players.keySet().forEach(playerId -> executeForPlayer(playerId, () -> {
			PlayerRef player = players.get(playerId);
			if (player != null) {
				player.sendMessage(message);
			}
		}));
	}

	private void executeForPlayer(UUID playerId, Runnable task) {
		PlayerRef player = players.get(playerId);
		if (player == null) {
			return;
		}
		World world = playerWorlds.get(playerId);
		if (world == null) {
			World loadedWorld = Universe.get().getWorld(player.getWorldUuid());
			if (loadedWorld == null) {
				task.run();
				return;
			}
			world = loadedWorld;
		}
		world.execute(task);
	}
}