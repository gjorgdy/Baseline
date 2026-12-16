package eu.hexasis.baseline.server.runtime;

import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;

import java.util.List;
import java.util.UUID;

/** Supplies platform-specific operations used by the shared Baseline server runtime. */
public interface ServerRuntimeHost<S> {
	/** Returns whether Baseline should run for the supplied server instance. */
	boolean isBaselineEnabled(S server);

	/** Loads or creates the Baseline configuration for the supplied server instance. */
	Config createConfig(S server);

	/** Creates the local whitelist snapshot cache for the supplied server instance. */
	Cache createWhitelistCache(S server, Config config);

	/** Creates the Baseline logger adapter for the platform. */
	Logger createLogger();

	/** Schedules a task on the supplied server's main thread. */
	void execute(S server, Runnable task);

	/** Disconnects the specified online player after their Baseline whitelist access is revoked. */
	void kickPlayer(S server, UUID playerId, String reason);

	/** Displays a relayed chat message using the platform's native server messaging API. */
	void displayMessage(S server, Config config, BaselineChatMessage message);

	/** Refreshes player-facing names and items after a relayed nickname update. */
	void refreshNickname(S server, UUID playerId);

	/** Displays a relayed event using the platform's native server messaging API. */
	void displayEvent(S server, Config config, BaselineEvent event);

	/** Delivers a private message only if its recipient is online when the server processes it. */
	void deliverPrivateMessage(S server, BaselinePrivateMessage message);

	/** Displays a private-message result to its sender if that player remains online. */
	void displayPrivateMessageResult(S server, BaselinePrivateMessageResult result);

	/** Delivers bounded mention suggestions to the requesting online player. */
	void deliverMentionSuggestions(
			S server, UUID playerId, UUID requestId, List<BaselineMentionSuggestion> suggestions);

	/** Returns the current players in the protocol representation used for status updates. */
	List<BaselineServerStatus.Player> players(S server);

	/** Returns the maximum player count configured for the supplied server instance. */
	int maxPlayers(S server);

	/** Returns whether the platform can receive the Baseline image-upload interaction. */
	default boolean supportsImageUploads(S server) {
		return true;
	}

	/** Logs a lifecycle warning through the platform's logger. */
	void warn(String message);
}