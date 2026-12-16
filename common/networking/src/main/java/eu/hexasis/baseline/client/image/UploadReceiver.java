package eu.hexasis.baseline.client.image;

import eu.hexasis.baseline.client.config.LanguageConfig;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class UploadReceiver implements AutoCloseable {
	private static final int MAX_QUEUED_CHUNKS = 1024;
	private static final int MAX_REPORTED_FAILURES = 256;
	private final RelayConnection connection;
	private final LanguageConfig language;
	private final Set<UUID> reportedFailures = new HashSet<>();
	private final ArrayDeque<UUID> reportedFailureOrder = new ArrayDeque<>();
	private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
			1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAX_QUEUED_CHUNKS), runnable -> {
				Thread thread = new Thread(runnable, "baseline-image-chunks");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());
	private final ScheduledExecutorService cleanupExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "baseline-image-cleanup");
		thread.setDaemon(true);
		return thread;
	});

	public UploadReceiver(RelayConnection connection) {
		this(connection, LanguageConfig.defaults());
	}

	public UploadReceiver(RelayConnection connection, LanguageConfig language) {
		this.connection = connection;
		this.language = language;
		cleanupExecutor.scheduleAtFixedRate(
				connection::cleanupIncompleteImageUploads, 30, 30, TimeUnit.SECONDS);
	}

	public void receive(
			UUID playerUuid,
			String playerName,
			BaselineImageUploadChunk chunk,
			Consumer<String> failureHandler) {
		receive(playerUuid, playerName, chunk, false, failureHandler);
	}

	public void receive(
			UUID playerUuid,
			String playerName,
			BaselineImageUploadChunk chunk,
			boolean globalChannel,
			Consumer<String> failureHandler) {
		try {
			executor.execute(() -> process(playerUuid, playerName, chunk, globalChannel, failureHandler));
		} catch (RejectedExecutionException exception) {
			reportFailure(chunk.uploadId(), language.imageUploadQueueFull(), failureHandler);
		}
	}

	public void removePlayer(UUID playerUuid) {
		connection.removeIncompleteImageUpload(playerUuid);
	}

	@Override
	public void close() {
		executor.shutdownNow();
		cleanupExecutor.shutdownNow();
		connection.clearIncompleteImageUploads();
	}

	private void process(
			UUID playerUuid,
			String playerName,
			BaselineImageUploadChunk chunk,
			boolean globalChannel,
			Consumer<String> failureHandler) {
		if (!connection.isConnected()) {
			reportFailure(chunk.uploadId(), language.baselineNotConnected(), failureHandler);
			return;
		}
		try {
			var completed = connection.acceptImageUploadChunk(playerUuid, playerName, chunk, globalChannel);
			if (completed.isEmpty()) {
				return;
			}
			BaselineImageUpload upload = completed.orElseThrow();
			RelayConnection.SendResult result = connection.sendImageUpload(upload);
			if (result != RelayConnection.SendResult.ACCEPTED) {
				reportFailure(chunk.uploadId(), result == RelayConnection.SendResult.NOT_CONNECTED
						? language.baselineNotConnected() : language.imageUploadBusy(), failureHandler);
			}
		} catch (RuntimeException exception) {
			reportFailure(chunk.uploadId(), language.imageUploadFailed(), failureHandler);
		}
	}

	private synchronized void reportFailure(UUID uploadId, String reason, Consumer<String> failureHandler) {
		if (!reportedFailures.add(uploadId)) {
			return;
		}
		reportedFailureOrder.addLast(uploadId);
		while (reportedFailureOrder.size() > MAX_REPORTED_FAILURES) {
			reportedFailures.remove(reportedFailureOrder.removeFirst());
		}
		failureHandler.accept(reason == null || reason.isBlank() ? language.imageUploadFailed() : reason);
	}
}