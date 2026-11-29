package eu.hexasis.baseline.client;

public interface BaselineLogger {
	void info(String message);

	void warn(String message);

	void warn(String message, Throwable error);
}
