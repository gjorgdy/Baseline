package eu.hexasis.baseline.hytale;

import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.event.events.player.AddPlayerToWorldEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerChatEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerConnectEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent;
import com.hypixel.hytale.server.core.event.events.player.RemovedPlayerFromWorldEvent;
import com.hypixel.hytale.server.core.modules.accesscontrol.AccessControlModule;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import eu.hexasis.baseline.client.config.ConfigCategory;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.server.config.GameServerConfig;
import eu.hexasis.baseline.server.runtime.ServerRuntime;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class BaselineHytalePlugin extends JavaPlugin {
	private static final long RUNTIME_TICK_INTERVAL_SECONDS = 1;
	private static final long RUNTIME_TICKS_PER_INTERVAL = 20;

	private final ServerRuntime<HytaleServer> runtime = new ServerRuntime<>();
	private final AtomicLong serverTicks = new AtomicLong();
	private final Set<UUID> disconnectingPlayers = ConcurrentHashMap.newKeySet();
	private HytaleServer server;
	private HytaleServerRuntimeHost host;
	private ScheduledFuture<?> statusTask;

	public BaselineHytalePlugin(JavaPluginInit init) {
		super(init);
	}

	RelayConnection connection() {
		return runtime.connection();
	}

	@Override
	protected void setup() {
		server = HytaleServer.get();
		host = new HytaleServerRuntimeHost(this);
		runtime.onServerStarting(server, host);
		AccessControlModule accessControl = AccessControlModule.get();
		if (accessControl == null) {
			throw new IllegalStateException("Hytale access control module is not available");
		}
		accessControl.registerAccessProvider(this::getDisconnectReason);
		getEventRegistry().registerAsyncGlobal(
				PlayerConnectEvent.class, event -> event.thenApply(this::handlePlayerConnect));
		getEventRegistry().registerGlobal(AddPlayerToWorldEvent.class, this::handlePlayerAddToWorld);
		getEventRegistry().registerGlobal(
				RemovedPlayerFromWorldEvent.class, this::handlePlayerRemovedFromWorld);
		getEventRegistry().registerGlobal(PlayerDisconnectEvent.class, this::handlePlayerDisconnect);
		getEventRegistry().registerAsyncGlobal(
				PlayerChatEvent.class, event -> event.thenApply(this::handlePlayerChat));
		getEntityStoreRegistry().registerSystem(new HytaleDeathEventSystem(this::handlePlayerDeath));
	}

	@Override
	protected void start() {
		runtime.onServerStarted(server, host);
		runtime.onServerTick(server, host, serverTicks.addAndGet(RUNTIME_TICKS_PER_INTERVAL));
		statusTask = server.getTaskScheduler().scheduleAtFixedRate(
				() -> runtime.onServerTick(server, host, serverTicks.addAndGet(RUNTIME_TICKS_PER_INTERVAL)),
				RUNTIME_TICK_INTERVAL_SECONDS, RUNTIME_TICK_INTERVAL_SECONDS, TimeUnit.SECONDS);
	}

	@Override
	protected void shutdown() {
		if (statusTask != null) {
			statusTask.cancel(false);
			statusTask = null;
		}
		if (server != null && host != null) {
			runtime.onServerStopping(server, host);
		}
	}

	private java.util.concurrent.CompletableFuture<Optional<Message>> getDisconnectReason(UUID playerId) {
		return runtime.isPlayerAllowedToJoinAsync(playerId.toString(), playerId)
				.thenApply(allowed -> allowed
						? Optional.<Message>empty()
						: Optional.of(Message.raw(disconnectMessage())))
				.exceptionally(failure -> Optional.of(Message.raw(disconnectMessage())));
	}

	private PlayerConnectEvent handlePlayerConnect(PlayerConnectEvent event) {
		var player = event.getPlayerRef();
		disconnectingPlayers.remove(player.getUuid());
		host.playerConnected(player, event.getWorld());
		runtime.updateConnectedPlayerUsername(server, player.getUuid(), player.getUsername());
		runtime.publishServerStatus(server);
		RelayConnection connection = runtime.connection();
		GameServerConfig config = runtime.config();
		if (connection != null && config != null) {
			HytaleEventPublisher.sendPlayerJoined(
					connection, color(config.joinEventColorHex()), player.getUuid(), player.getUsername());
		}
		return event;
	}

	private void handlePlayerAddToWorld(AddPlayerToWorldEvent event) {
		PlayerRef player = event.getHolder().getComponent(PlayerRef.getComponentType());
		if (player != null) {
			boolean changedDimension = host.playerEnteredWorld(player.getUuid(), event.getWorld());
			GameServerConfig config = runtime.config();
			ConfigCategory dimensionMappings = config == null
					? ConfigCategory.empty() : config.category("dimensions");
			String dimensionName = HytaleDimensionNameFormatter.format(event.getWorld().getName(), dimensionMappings);
			event.setJoinMessage(Message.raw(HytaleEventPublisher.worldEntryMessage(
					changedDimension, player.getUuid(), player.getUsername(), dimensionName)));
			if (changedDimension) {
				RelayConnection connection = runtime.connection();
				if (connection != null && config != null) {
					HytaleEventPublisher.sendDimensionChanged(
							connection, color(config.dimensionChangedEventColorHex()),
							player.getUuid(), player.getUsername(), dimensionName);
				}
			}
		}
	}

	private void handlePlayerDisconnect(PlayerDisconnectEvent event) {
		var player = event.getPlayerRef();
		if (!host.playerDisconnected(player.getUuid())) {
			return;
		}
		disconnectingPlayers.add(player.getUuid());
		runtime.publishServerStatus(server);
		RelayConnection connection = runtime.connection();
		GameServerConfig config = runtime.config();
		if (connection != null && config != null) {
			HytaleEventPublisher.sendPlayerLeft(
					connection, color(config.leaveEventColorHex()), player.getUuid(), player.getUsername());
		}
	}

	private void handlePlayerRemovedFromWorld(RemovedPlayerFromWorldEvent event) {
		PlayerRef player = event.getHolder().getComponent(PlayerRef.getComponentType());
		if (player != null && disconnectingPlayers.remove(player.getUuid())) {
			event.setLeaveMessage(Message.raw(
					HytaleEventPublisher.playerLeftMessage(player.getUuid(), player.getUsername())));
		}
	}

	private void handlePlayerDeath(PlayerRef player, DeathComponent death) {
		RelayConnection connection = runtime.connection();
		GameServerConfig config = runtime.config();
		if (connection != null && config != null) {
			String deathMessage = death.getDeathMessage() == null
					? null : death.getDeathMessage().getAnsiMessage();
			HytaleEventPublisher.sendPlayerDied(connection, color(config.deathEventColorHex()),
					player.getUuid(), player.getUsername(), deathMessage);
		}
	}

	private PlayerChatEvent handlePlayerChat(PlayerChatEvent event) {
		GameServerConfig config = runtime.config();
		if (config == null) {
			return event;
		}
		event.setCancelled(true);
		var sender = event.getSender();
		RelayConnection connection = runtime.connection();
		if (connection == null) {
			host.displayMessage(server, config, RelayConnection.offlineChatMessage(
					config, sender.getUuid(), sender.getUsername(), event.getContent()));
			return event;
		}
		RelayConnection.SendResult result = connection.sendChat(
				sender.getUuid(), sender.getUsername(), event.getContent());
		if (result == RelayConnection.SendResult.QUEUE_FULL) {
			sender.sendMessage(Message.raw(config.language().baselineBusy()));
		}
		return event;
	}

	private String disconnectMessage() {
		GameServerConfig config = runtime.config();
		return config == null ? "Unable to verify Baseline server access."
				: config.language().whitelistLoginDenied();
	}

	private static int color(String colorHex) {
		return Integer.parseInt(colorHex.substring(1), 16);
	}
}