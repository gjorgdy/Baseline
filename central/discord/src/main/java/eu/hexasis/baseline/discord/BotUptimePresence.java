package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Activity;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

final class BotUptimePresence implements AutoCloseable {
	private static final Duration UPDATE_INTERVAL = Duration.ofMinutes(1);
	private final JDA jda;
	private final Warnings warnings;
	private final LongSupplier nanoTime;
	private final Duration updateInterval;
	private ScheduledExecutorService updater;
	private long startedAtNanos;
	private String currentActivityText;

	BotUptimePresence(JDA jda, Warnings warnings) {
		this(jda, warnings, System::nanoTime, UPDATE_INTERVAL);
	}

	BotUptimePresence(JDA jda, Warnings warnings, LongSupplier nanoTime, Duration updateInterval) {
		this.jda = Objects.requireNonNull(jda);
		this.warnings = Objects.requireNonNull(warnings);
		this.nanoTime = Objects.requireNonNull(nanoTime);
		this.updateInterval = Objects.requireNonNull(updateInterval);
		if (updateInterval.isZero() || updateInterval.isNegative() || updateInterval.toMillis() == 0) {
			throw new IllegalArgumentException("Bot uptime presence update interval must be at least one millisecond");
		}
	}

	synchronized void start() {
		if (updater != null) {
			return;
		}
		startedAtNanos = nanoTime.getAsLong();
		refreshActivitySafely();
		updater = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "baseline-discord-uptime-presence");
			thread.setDaemon(true);
			return thread;
		});
		long intervalMillis = updateInterval.toMillis();
		updater.scheduleWithFixedDelay(
				this::refreshActivitySafely, intervalMillis, intervalMillis, TimeUnit.MILLISECONDS);
	}

	private synchronized void refreshActivitySafely() {
		try {
			long elapsedNanos = Math.max(0, nanoTime.getAsLong() - startedAtNanos);
			String activityText = activityText(Duration.ofNanos(elapsedNanos));
			if (activityText.equals(currentActivityText)) {
				return;
			}
			jda.getPresence().setActivity(Activity.playing(activityText));
			currentActivityText = activityText;
		} catch (RuntimeException failure) {
			warnings.warn("Could not update Discord bot uptime presence: " + failure.getMessage());
		}
	}

	static String activityText(Duration uptime) {
		Objects.requireNonNull(uptime);
		long seconds = Math.max(0, uptime.getSeconds());
		if (seconds < 60) {
			return "online for less than a minute";
		}
		if (seconds < 60 * 60) {
			return pluralizedDuration(seconds / 60, "minute");
		}
		if (seconds < 24 * 60 * 60) {
			return pluralizedDuration(seconds / (60 * 60), "hour");
		}
		return pluralizedDuration(seconds / (24 * 60 * 60), "day");
	}

	private static String pluralizedDuration(long amount, String unit) {
		return "online for " + amount + " " + unit + (amount == 1 ? "" : "s");
	}

	@Override
	public synchronized void close() {
		if (updater != null) {
			updater.shutdownNow();
			updater = null;
		}
	}
}