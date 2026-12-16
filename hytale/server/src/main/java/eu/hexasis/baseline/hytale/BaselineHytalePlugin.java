package eu.hexasis.baseline.hytale;

import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.event.events.player.PlayerChatEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerConnectEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent;
import com.hypixel.hytale.server.core.modules.accesscontrol.AccessControlModule;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.server.runtime.ServerRuntime;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class BaselineHytalePlugin extends JavaPlugin {
	private static final long STATUS_INTERVAL_SECONDS = 10;

	private final ServerRuntime<HytaleServer> runtime = new ServerRuntime<>();
	private final AtomicLong serverTicks = new AtomicLong();
	private HytaleServer server;
	private HytaleServerRuntimeHost host;
	private ScheduledFuture<?> statusTask;

	public BaselineHytalePlugin(JavaPluginInit init) {
		super(init);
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
		getEventRegistry().registerGlobal(PlayerDisconnectEvent.class, this::handlePlayerDisconnect);
		getEventRegistry().registerAsyncGlobal(
				PlayerChatEvent.class, event -> event.thenApply(this::handlePlayerChat));
	}

	@Override
	protected void start() {
		runtime.onServerStarted(server, host);
		statusTask = server.getTaskScheduler().scheduleAtFixedRate(
				() -> runtime.onServerTick(server, host, serverTicks.addAndGet(200)),
				STATUS_INTERVAL_SECONDS, STATUS_INTERVAL_SECONDS, TimeUnit.SECONDS);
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
		host.playerConnected(player, event.getWorld());
		runtime.updateConnectedPlayerUsername(server, player.getUuid(), player.getUsername());
		runtime.publishServerStatus(server);
		RelayConnection connection = runtime.connection();
		Config config = runtime.config();
		if (connection != null && config != null) {
			connection.sendEvent(
					color(config.joinEventColorHex()), "player_joined", "Player joined",
					player.getUsername() + " joined the server", null);
		}
		return event;
	}

	private void handlePlayerDisconnect(PlayerDisconnectEvent event) {
		var player = event.getPlayerRef();
		host.playerDisconnected(player.getUuid());
		runtime.publishServerStatus(server);
		RelayConnection connection = runtime.connection();
		Config config = runtime.config();
		if (connection != null && config != null) {
			connection.sendEvent(
					color(config.leaveEventColorHex()), "player_left", "Player left",
					player.getUsername() + " left the server", null);
		}
	}

	private PlayerChatEvent handlePlayerChat(PlayerChatEvent event) {
		Config config = runtime.config();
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
		Config config = runtime.config();
		return config == null ? "Unable to verify Baseline server access."
				: config.language().whitelistLoginDenied();
	}

	private static int color(String colorHex) {
		return Integer.parseInt(colorHex.substring(1), 16);
	}
}