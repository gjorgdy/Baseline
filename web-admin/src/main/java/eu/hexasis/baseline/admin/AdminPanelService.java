package eu.hexasis.baseline.admin;

import com.google.gson.JsonObject;

/** Supplies the central server data and operations displayed by the admin panel. */
public interface AdminPanelService {
	/**
	 * Returns the current account, server, and Discord integration overview.
	 *
	 * @return overview data as a JSON object
	 * @throws Exception if the overview cannot be loaded
	 */
	JsonObject overview() throws Exception;

	/**
	 * Reports whether the central service can accept normal operations.
	 *
	 * @return true when the service is ready, otherwise false
	 */
	default boolean isReady() {
		return true;
	}

	/**
	 * Performs one named administrative action with its structured form fields.
	 *
	 * @param action allow-listed action identifier selected by the panel
	 * @param fields action-specific values submitted by the panel
	 * @return human-readable operation output
	 * @throws Exception if the action cannot be completed
	 */
	String perform(String action, JsonObject fields) throws Exception;
}