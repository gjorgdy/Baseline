package eu.hexasis.baseline.discord;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Resolves the current Minecraft username for a player profile UUID. */
public interface MinecraftProfileNameResolver {
	/**
	 * Looks up the current username associated with a Minecraft profile UUID.
	 *
	 * @param profileId Minecraft player UUID
	 * @return a future containing the username, or empty when no profile exists; the future completes exceptionally
	 *         if the lookup fails or returns an invalid response
	 * @throws IllegalArgumentException if the profile UUID is null
	 */
	CompletableFuture<Optional<String>> resolveUsername(UUID profileId);
}