package eu.hexasis.baseline.shared.runtime;

import eu.hexasis.baseline.server.runtime.ServerRuntime;
import eu.hexasis.baseline.server.runtime.ServerRuntimeHost;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Adds wall-clock status reporting for Minecraft servers whose main thread may pause between ticks. */
public final class MinecraftServerRuntime<S> extends ServerRuntime<S> {
	private static final long DEFAULT_STATUS_UPDATE_INTERVAL_MILLIS = TimeUnit.SECONDS.toMillis(10);

	private final long statusUpdateIntervalMillis;
	private ScheduledExecutorService statusUpdateExecutor;

	public MinecraftServerRuntime() {
		this(DEFAULT_STATUS_UPDATE_INTERVAL_MILLIS);
	}

	MinecraftServerRuntime(long statusUpdateIntervalMillis) {
		if (statusUpdateIntervalMillis <= 0) {
			throw new IllegalArgumentException("Status update interval must be positive.");
		}
		this.statusUpdateIntervalMillis = statusUpdateIntervalMillis;
	}

	@Override
	public synchronized void onServerStarted(S server, ServerRuntimeHost<S> runtimeHost) {
		stopStatusUpdates();
		super.onServerStarted(server, runtimeHost);
		if (connection() == null) {
			return;
		}
		refreshServerStatusSnapshot(server);
		statusUpdateExecutor = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "baseline-minecraft-status");
			thread.setDaemon(true);
			return thread;
		});
		statusUpdateExecutor.scheduleAtFixedRate(
				this::publishStatusWhenMainThreadIsIdle,
				statusUpdateIntervalMillis,
				statusUpdateIntervalMillis,
				TimeUnit.MILLISECONDS);
	}

	@Override
	public synchronized void onServerStopping(S server, ServerRuntimeHost<S> runtimeHost) {
		stopStatusUpdates();
		super.onServerStopping(server, runtimeHost);
	}

	private void stopStatusUpdates() {
		if (statusUpdateExecutor != null) {
			statusUpdateExecutor.shutdownNow();
			statusUpdateExecutor = null;
		}
	}

	private void publishStatusWhenMainThreadIsIdle() {
		if (!hasRecentServerTick(statusUpdateIntervalMillis)) {
			publishServerStatusSnapshot();
		}
	}
}