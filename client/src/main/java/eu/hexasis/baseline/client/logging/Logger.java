package eu.hexasis.baseline.client.logging;

public interface Logger {
	void info(String message);

	void warn(String message);

	void warn(String message, Throwable error);
}
