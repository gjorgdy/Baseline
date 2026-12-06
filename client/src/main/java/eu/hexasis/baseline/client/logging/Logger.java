package eu.hexasis.baseline.client.logging;

public interface Logger {
	/** Logs an informational message. */
	void info(String message);

	/** Logs a warning message. */
	void warn(String message);

	/** Logs a warning message together with the error that caused it. */
	void warn(String message, Throwable error);
}
