package eu.hexasis.baseline.discord;

import java.sql.SQLException;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class EventTaskExecutor implements AutoCloseable {
	private static final int MAX_ATTEMPTS = 3;
	private static final int QUEUE_CAPACITY = 256;
	private final Warnings warnings;
	private final ThreadPoolExecutor executor;

	public EventTaskExecutor(Warnings warnings) {
		this.warnings = warnings;
		executor = new ThreadPoolExecutor(
				2, 2, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(QUEUE_CAPACITY), task -> {
					Thread thread = new Thread(task, "baseline-discord-events");
					thread.setDaemon(true);
					return thread;
				}, new ThreadPoolExecutor.AbortPolicy());
	}

	public void execute(String operation, Task task) {
		execute(operation, task, ignored -> { });
	}

	public void execute(String operation, Task task, Consumer<Throwable> failureHandler) {
		Objects.requireNonNull(operation);
		Objects.requireNonNull(task);
		Objects.requireNonNull(failureHandler);
		try {
			executor.execute(() -> run(operation, task, failureHandler));
		} catch (RejectedExecutionException failure) {
			reportFailure(operation, failure, failureHandler);
		}
	}

	private void run(String operation, Task task, Consumer<Throwable> failureHandler) {
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			try {
				task.run();
				return;
			} catch (SQLException failure) {
				if (attempt == MAX_ATTEMPTS) {
					reportFailure(operation, failure, failureHandler);
					return;
				}
				warnings.warn("Could not " + operation + " (attempt " + attempt + "/" + MAX_ATTEMPTS
						+ "); retrying after database failure: " + describe(failure));
				try {
					Thread.sleep(250L * attempt);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					reportFailure(operation, interrupted, failureHandler);
					return;
				}
			} catch (Exception failure) {
				reportFailure(operation, failure, failureHandler);
				return;
			}
		}
	}

	private void reportFailure(String operation, Throwable failure, Consumer<Throwable> failureHandler) {
		warnings.warn("Could not " + operation + ": " + describe(failure));
		try {
			failureHandler.accept(failure);
		} catch (RuntimeException callbackFailure) {
			warnings.warn("Could not handle the failure of " + operation + ": " + describe(callbackFailure));
		}
	}

	private static String describe(Throwable failure) {
		String message = failure.getMessage();
		return failure.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
	}

	@Override
	public void close() {
		executor.shutdown();
		try {
			if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
				executor.shutdownNow();
			}
		} catch (InterruptedException failure) {
			executor.shutdownNow();
			Thread.currentThread().interrupt();
		}
	}

	/** A checked-exception-capable operation submitted to the Discord event executor. */
	@FunctionalInterface
	public interface Task {
		/**
		 * Runs one asynchronous Discord integration operation.
		 *
		 * @throws Exception if the operation fails
		 */
		void run() throws Exception;
	}
}