package eu.hexasis.baseline.shared.runtime;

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

/** Supplies loader-specific operations used by the shared Minecraft server runtime. */
public interface MinecraftServerRuntimeHost<S> {
	/** Returns whether Baseline should run for the supplied server. */
	boolean isBaselineEnabled(S server);

	/** Loads or creates the Baseline configuration for the supplied server. */
	Config createConfig(S server);

	/** Creates the local whitelist snapshot cache for the supplied server. */
	Cache createWhitelistCache(S server, Config config);

	/** Creates the Baseline logger adapter for the supplied loader. */
	Logger createLogger();

	/** Schedules a task on the supplied server's main thread. */
	void execute(S server, Runnable task);

	/** Disconnects the specified online player after their Baseline whitelist access is revoked. */
	void kickPlayer(S server, UUID playerId, String reason);

	/** Displays a relayed chat message using the supplied loader's Minecraft API. */
	void displayMessage(S server, Config config, BaselineChatMessage message);

	/** Refreshes the player list and nickname-bearing items for a relayed nickname update. */
	void refreshNickname(S server, UUID playerId);

	/** Displays a relayed event using the supplied loader's Minecraft API. */
	void displayEvent(S server, Config config, BaselineEvent event);

	/** Delivers a private message only if its recipient is online when the server processes it. */
	void deliverPrivateMessage(S server, BaselinePrivateMessage message);

	/** Displays the result of a private-message request to its sender if that player remains online. */
	void displayPrivateMessageResult(S server, BaselinePrivateMessageResult result);

	/**
	 * Delivers the suggestions from one client query to that player if they remain online.
	 *
	 * @param server server processing the response
	 * @param playerId UUID of the player who made the query
	 * @param requestId client-generated request UUID to preserve response correlation
	 * @param suggestions bounded linked-user suggestion list
	 */
	void deliverMentionSuggestions(
			S server, UUID playerId, UUID requestId, List<BaselineMentionSuggestion> suggestions);

	/** Returns the current players in the protocol representation used for status updates. */
	List<BaselineServerStatus.Player> players(S server);

	/** Returns the maximum player count configured for the supplied server. */
	int maxPlayers(S server);

	/** Logs a lifecycle warning through the supplied loader's logger. */
	void warn(String message);
}