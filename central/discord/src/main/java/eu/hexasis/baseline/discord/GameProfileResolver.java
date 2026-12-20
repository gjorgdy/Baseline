package eu.hexasis.baseline.discord;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Resolves supported game player usernames and UUIDs. */
public interface GameProfileResolver {
	/**
	 * Resolves a username to its game profile UUID.
	 *
	 * @param platform game platform, either {@code minecraft} or {@code hytale}
	 * @param username player username
	 * @return a future containing the profile UUID, or empty when no profile exists
	 * @throws IllegalArgumentException if the platform or username is invalid
	 */
	CompletableFuture<Optional<UUID>> resolve(String platform, String username);

	/**
	 * Resolves a game profile UUID to its current username.
	 *
	 * @param platform game platform, either {@code minecraft} or {@code hytale}
	 * @param playerId player UUID
	 * @return a future containing the current username, or empty when no profile exists
	 * @throws IllegalArgumentException if the platform or UUID is invalid
	 */
	CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId);
}