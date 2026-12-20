package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class DiscordListenerFactoryTest {
	@Test
	@Tag("TestID=VCS-UT-DI-004")
	void standardFactoryComposesTheDiscordListenerGroup() {
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		Warnings warnings = new Warnings(configuration);
		try (EventTaskExecutor eventTasks = new EventTaskExecutor(warnings)) {
			Context context = new Context(configuration, null, "baseline/general", null, warnings, eventTasks);
			GameProfileResolver profileResolver = new GameProfileResolver() {
				@Override
				public CompletableFuture<Optional<UUID>> resolve(String platform, String username) {
					return CompletableFuture.completedFuture(Optional.empty());
				}

				@Override
				public CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId) {
					return CompletableFuture.completedFuture(Optional.empty());
				}
			};
			DiscordListenerComponents components = DiscordListenerFactory.standard()
					.create(context, ignored -> { }, profileResolver, null);
			try {
				assertEquals(4, components.eventListeners().size());
			} finally {
				components.close();
			}
		}
	}
}