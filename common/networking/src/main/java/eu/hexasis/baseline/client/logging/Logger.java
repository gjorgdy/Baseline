package eu.hexasis.baseline.client.logging;

/** Platform-neutral logging operations used by Baseline networking and runtime code. */
public interface Logger {
	/**
	 * Logs an informational message.
	 *
	 * @param message information to log
	 */
	void info(String message);

	/**
	 * Logs a warning message.
	 *
	 * @param message warning to log
	 */
	void warn(String message);

	/**
	 * Logs a warning message together with the error that caused it.
	 *
	 * @param message warning to log
	 * @param error cause associated with the warning
	 */
	void warn(String message, Throwable error);
}
