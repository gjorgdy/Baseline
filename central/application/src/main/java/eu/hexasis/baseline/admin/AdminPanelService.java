package eu.hexasis.baseline.admin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.function.Consumer;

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
	 * Returns editable server settings without exposing stored credentials.
	 *
	 * @return settings data safe to send to the browser
	 * @throws Exception if settings cannot be loaded
	 */
	default JsonObject settings() throws Exception {
		return new JsonObject();
	}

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
	 * Returns recent redacted Discord permission and integration diagnostics.
	 *
	 * @return recent actionable warnings without credential or raw exception details
	 * @throws Exception if diagnostics cannot be read
	 */
	default JsonArray discordDiagnostics() throws Exception {
		return new JsonArray();
	}

	/**
	 * Returns recent Discord webhook delivery states and bounded retry history.
	 *
	 * @return delivery snapshots without message bodies or webhook credentials
	 * @throws Exception if delivery history cannot be read
	 */
	default JsonArray webhookDeliveries() throws Exception {
		return new JsonArray();
	}

	/**
	 * Registers a listener for sanitized relay-traffic events while an admin event stream is connected.
	 *
	 * @param listener callback that receives each live relay event
	 */
	default void addRelayTrafficListener(Consumer<JsonObject> listener) {
	}

	/**
	 * Removes a listener previously registered for live relay traffic.
	 *
	 * @param listener callback to remove
	 */
	default void removeRelayTrafficListener(Consumer<JsonObject> listener) {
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
	 * Returns aggregate player statistics for a preset period or an explicit inclusive UTC date interval.
	 *
	 * @param range supported preset, or {@code custom} when both dates are supplied
	 * @param serverId optional configured game-server identifier
	 * @param userId optional Baseline account identifier
	 * @param startDate inclusive start date in ISO-8601 UTC date format, or null for a preset
	 * @param endDate inclusive end date in ISO-8601 UTC date format, or null for a preset
	 * @return aggregate statistics and available filter options
	 * @throws Exception if the statistics cannot be loaded or the service does not support custom dates
	 */
	default JsonObject playerStatistics(
			String range, String serverId, String userId, String startDate, String endDate) throws Exception {
		if (startDate != null || endDate != null) {
			throw new UnsupportedOperationException("Explicit statistics date ranges are not supported");
		}
		return playerStatistics(range, serverId, userId);
	}

	/**
	 * Returns session counts grouped by approximate location for the requested period and optional server filter.
	 *
	 * @param range one of the service-supported date ranges
	 * @param serverId optional configured game-server identifier
	 * @return aggregate location counts without player identifiers or IP addresses
	 * @throws Exception if the location aggregates cannot be loaded
	 */
	default JsonObject sessionGeography(String range, String serverId) throws Exception {
		return new JsonObject();
	}

	/**
	 * Returns aggregate session locations for a preset period or an explicit inclusive UTC date interval.
	 *
	 * @param range supported preset, or {@code custom} when both dates are supplied
	 * @param serverId optional configured game-server identifier
	 * @param startDate inclusive start date in ISO-8601 UTC date format, or null for a preset
	 * @param endDate inclusive end date in ISO-8601 UTC date format, or null for a preset
	 * @return aggregate location counts without player identifiers or IP addresses
	 * @throws Exception if locations cannot be loaded or the service does not support custom dates
	 */
	default JsonObject sessionGeography(String range, String serverId, String startDate, String endDate)
			throws Exception {
		if (startDate != null || endDate != null) {
			throw new UnsupportedOperationException("Explicit geography date ranges are not supported");
		}
		return sessionGeography(range, serverId);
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

	/**
	 * Performs an admin action with the authenticated OIDC subject for audit attribution.
	 *
	 * @param action action identifier
	 * @param fields action fields
	 * @param sourceAddress remote address observed by the panel
	 * @param operatorIdentity verified OIDC subject of the operator
	 * @return operation result
	 * @throws Exception if the action fails
	 */
	default String perform(String action, JsonObject fields, String sourceAddress, String operatorIdentity)
			throws Exception {
		return perform(action, fields, sourceAddress);
	}

	/**
	 * Notifies the service that a successful administrative action response has been sent to the client.
	 *
	 * @param action successfully completed action identifier
	 */
	default void afterActionResponse(String action) {
	}
}