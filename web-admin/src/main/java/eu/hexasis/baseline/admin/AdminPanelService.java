package eu.hexasis.baseline.admin;

import com.google.gson.JsonArray;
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
	 * Returns recent redacted administrative action records for the audit view.
	 *
	 * @return recent audit entries as a JSON array, or an empty array when auditing is unavailable
	 * @throws Exception if audit entries cannot be read
	 */
	default JsonArray auditLog() throws Exception {
		return new JsonArray();
	}

	/**
	 * Returns aggregate player statistics for the requested period and optional server filter.
	 *
	 * @param range one of the service-supported date ranges
	 * @param serverId optional configured game-server identifier
	 * @return aggregate statistics
	 * @throws Exception if the statistics cannot be loaded
	 */
	default JsonObject playerStatistics(String range, String serverId) throws Exception {
		return new JsonObject();
	}

	/**
	 * Returns aggregate player statistics for the requested period and optional server and user filters.
	 *
	 * @param range one of the service-supported date ranges
	 * @param serverId optional configured game-server identifier
	 * @param userId optional Baseline account identifier
	 * @return aggregate statistics and available filter options
	 * @throws Exception if the statistics cannot be loaded
	 */
	default JsonObject playerStatistics(String range, String serverId, String userId) throws Exception {
		return playerStatistics(range, serverId);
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

	/**
	 * Performs an administrative action while supplying its network source address when available.
	 *
	 * @param action allow-listed action identifier selected by the panel
	 * @param fields action-specific values submitted by the panel
	 * @param sourceAddress request source address, or null when unavailable
	 * @return human-readable operation output
	 * @throws Exception if the action cannot be completed
	 */
	default String perform(String action, JsonObject fields, String sourceAddress) throws Exception {
		return perform(action, fields);
	}
}