package eu.hexasis.baseline.discord;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Resolves a Minecraft username to its player UUID. */
public interface MinecraftUsernameResolver {
	/**
	 * Looks up the UUID associated with a Minecraft username.
	 *
	 * @param username Minecraft player username
	 * @return a future containing the UUID, or empty when no profile exists; the future completes exceptionally if the
	 *         lookup fails or returns an invalid response
	 * @throws IllegalArgumentException if the username is not valid
	 */
	CompletableFuture<Optional<UUID>> resolve(String username);
}