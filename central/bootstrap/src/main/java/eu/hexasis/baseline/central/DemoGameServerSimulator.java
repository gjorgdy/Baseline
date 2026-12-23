package eu.hexasis.baseline.central;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

final class DemoGameServerSimulator implements AutoCloseable {
	private static final long CONNECTION_CHECK_SECONDS = 1;
	private static final long STATUS_REFRESH_SECONDS = 12;
	private final URI relayUri;
	private final Map<String, String> serverTokens;
	private final Map<String, DemoGameServerClient> clients = new LinkedHashMap<>();
	private final ScheduledExecutorService statusUpdates = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "baseline-demo-game-servers");
		thread.setDaemon(true);
		return thread;
	});
	private boolean started;
	private long nextStatusRefreshAtMillis;

	DemoGameServerSimulator(URI relayUri, Map<String, String> serverTokens) {
		this.relayUri = relayUri;
		this.serverTokens = Map.copyOf(serverTokens);
	}

	synchronized void start() {
		if (started) {
			throw new IllegalStateException("Demo game-server simulator has already started");
		}
		started = true;
		for (int serverIndex = 0; serverIndex < DemoDataSeeder.SERVER_COUNT; serverIndex++) {
			connectServer(serverIndex);
		}
		nextStatusRefreshAtMillis = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(STATUS_REFRESH_SECONDS);
		statusUpdates.scheduleAtFixedRate(this::refreshStatuses, CONNECTION_CHECK_SECONDS,
				CONNECTION_CHECK_SECONDS, TimeUnit.SECONDS);
	}

	private synchronized void refreshStatuses() {
		if (!started) {
			return;
		}
		long currentTimeMillis = System.currentTimeMillis();
		boolean shouldRefreshStatuses = currentTimeMillis >= nextStatusRefreshAtMillis;
		for (int serverIndex = 0; serverIndex < DemoDataSeeder.SERVER_COUNT; serverIndex++) {
			String serverId = DemoDataSeeder.serverId(serverIndex);
			DemoGameServerClient client = clients.get(serverId);
			if (client == null || client.isClosed()) {
				connectServer(serverIndex);
			} else if (shouldRefreshStatuses) {
				client.publishNextStatus();
			}
		}
		if (shouldRefreshStatuses) {
			nextStatusRefreshAtMillis = currentTimeMillis + TimeUnit.SECONDS.toMillis(STATUS_REFRESH_SECONDS);
		}
	}

	private void connectServer(int serverIndex) {
		String serverId = DemoDataSeeder.serverId(serverIndex);
		String serverToken = serverTokens.get(serverId);
		if (serverToken == null) {
			throw new IllegalStateException("Missing demo authentication token for " + serverId);
		}
		DemoGameServerClient client = new DemoGameServerClient(
				relayUri, serverId, DemoDataSeeder.serverName(serverIndex), serverToken, serverIndex);
		clients.put(serverId, client);
		client.connect();
	}

	@Override
	public synchronized void close() {
		started = false;
		statusUpdates.shutdownNow();
		clients.values().forEach(DemoGameServerClient::close);
		clients.clear();
	}
}