package eu.hexasis.baseline.server.runtime;

import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.server.config.GameServerConfig;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;

import java.util.List;
import java.util.UUID;

/** Supplies platform-specific operations used by the shared Baseline server runtime. */
public interface ServerRuntimeHost<S> {
	/**
	 * Determines whether Baseline is enabled for a server instance.
	 *
	 * @param server platform server instance to inspect
	 * @return {@code true} when the shared Baseline runtime should start for this server
	 */
	boolean isBaselineEnabled(S server);

	/**
	 * Loads or creates the Baseline configuration associated with a server instance.
	 *
	 * @param server platform server instance whose configuration is needed
	 * @return configuration to use for this server
	 */
	GameServerConfig createConfig(S server);

	/**
	 * Creates the local whitelist snapshot cache associated with a server instance.
	 *
	 * @param server platform server instance whose cache is needed
	 * @param config configuration containing the cache location and related settings
	 * @return initialized whitelist cache
	 */
	Cache createWhitelistCache(S server, GameServerConfig config);

	/**
	 * Creates a logger adapter backed by the platform's logging facility.
	 *
	 * @return logger for shared Baseline runtime messages
	 */
	Logger createLogger();

	/**
	 * Schedules a task for execution on the supplied server's main thread.
	 *
	 * @param server platform server whose main thread should run the task
	 * @param task work to schedule
	 */
	void execute(S server, Runnable task);

	/**
	 * Disconnects an online player after their Baseline whitelist access is revoked.
	 *
	 * @param server platform server hosting the player
	 * @param playerId UUID of the player to disconnect
	 * @param reason message explaining the disconnection
	 */
	void kickPlayer(S server, UUID playerId, String reason);

	/**
	 * Displays a relayed chat message using the platform's native server messaging API.
	 *
	 * @param server platform server on which to display the message
	 * @param config server configuration controlling presentation
	 * @param message relayed Baseline chat message
	 */
	void displayMessage(S server, GameServerConfig config, BaselineChatMessage message);

	/**
	 * Refreshes player-facing names and items after a relayed nickname update.
	 *
	 * @param server platform server containing the player
	 * @param playerId UUID of the player whose presentation should be refreshed
	 */
	void refreshNickname(S server, UUID playerId);

	/**
	 * Displays a relayed event using the platform's native server messaging API.
	 *
	 * @param server platform server on which to display the event
	 * @param config server configuration controlling presentation
	 * @param event relayed Baseline event
	 */
	void displayEvent(S server, GameServerConfig config, BaselineEvent event);

	/**
	 * Delivers a private message only if its recipient is online when the server processes it.
	 *
	 * @param server platform server on which to process the message
	 * @param message relayed private message and recipient details
	 */
	void deliverPrivateMessage(S server, BaselinePrivateMessage message);

	/**
	 * Displays a private-message result to its sender if that player remains online.
	 *
	 * @param server platform server on which to display the result
	 * @param result result of processing the private message
	 */
	void displayPrivateMessageResult(S server, BaselinePrivateMessageResult result);

	/**
	 * Delivers mention suggestions to the requesting online player.
	 *
	 * @param server platform server processing the request
	 * @param playerId UUID of the player who requested suggestions
	 * @param requestId identifier that correlates the suggestions with the request
	 * @param suggestions bounded list of matching player suggestions
	 */
	void deliverMentionSuggestions(
			S server, UUID playerId, UUID requestId, List<BaselineMentionSuggestion> suggestions);

	/**
	 * Delivers the latest Discord guild emoji snapshot to connected clients that advertise Baseline's optional payload.
	 *
	 * @param server platform server whose compatible clients should receive the snapshot
	 * @param emojis validated guild emoji descriptors received from Central
	 */
	default void deliverDiscordEmojiSnapshot(S server, List<BaselineDiscordEmoji> emojis) {
	}

	/**
	 * Returns the current online players in the protocol representation used for status updates.
	 *
	 * @param server platform server whose players should be listed
	 * @return current online players represented for the Baseline protocol
	 */
	List<BaselineServerStatus.Player> players(S server);

	/**
	 * Returns the configured maximum player count for a server instance.
	 *
	 * @param server platform server to inspect
	 * @return maximum supported online-player count
	 */
	int maxPlayers(S server);

	/**
	 * Determines whether the platform can receive the Baseline image-upload interaction.
	 *
	 * @param server platform server to inspect
	 * @return {@code true} when image uploads can be offered to players; the default is {@code true}
	 */
	default boolean supportsImageUploads(S server) {
		return true;
	}

	/**
	 * Logs a warning related to the shared runtime lifecycle.
	 *
	 * @param message warning text to send to the platform logger
	 */
	void warn(String message);
}