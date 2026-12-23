package eu.hexasis.baseline.central;

import eu.hexasis.baseline.discord.GameProfileResolver;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class DemoGameProfileResolver implements GameProfileResolver {
	@Override
	public CompletableFuture<Optional<UUID>> resolve(String platform, String username) {
		return CompletableFuture.completedFuture(Optional.empty());
	}

	@Override
	public CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId) {
		return CompletableFuture.completedFuture(Optional.empty());
	}
}