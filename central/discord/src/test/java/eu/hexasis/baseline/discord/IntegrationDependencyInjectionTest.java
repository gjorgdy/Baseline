package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertSame;

final class IntegrationDependencyInjectionTest {
	@Test
	@Tag("TestID=VCS-UT-DI-005")
	void integrationPassesItsDependenciesToTheInjectedListenerFactory() {
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		AccountStore accounts = (AccountStore) Proxy.newProxyInstance(
				AccountStore.class.getClassLoader(), new Class<?>[] {AccountStore.class}, (proxy, method, arguments) -> null);
		Warnings warnings = new Warnings(configuration);
		AtomicReference<Context> receivedContext = new AtomicReference<>();
		AtomicReference<Consumer<String>> receivedInboundFrames = new AtomicReference<>();
		AtomicReference<GameProfileResolver> receivedProfileResolver = new AtomicReference<>();
		AtomicReference<JDA> receivedJda = new AtomicReference<>();
		Consumer<String> inboundFrames = ignored -> { };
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
		DiscordListenerComponents components = (DiscordListenerComponents) Proxy.newProxyInstance(
				DiscordListenerComponents.class.getClassLoader(),
				new Class<?>[] {DiscordListenerComponents.class},
				(proxy, method, arguments) -> method.getName().equals("eventListeners") ? List.of() : null);
		DiscordListenerFactory listenerFactory = (context, frames, resolver, jda) -> {
			receivedContext.set(context);
			receivedInboundFrames.set(frames);
			receivedProfileResolver.set(resolver);
			receivedJda.set(jda);
			return components;
		};
		try (EventTaskExecutor eventTasks = new EventTaskExecutor(warnings)) {
			Integration integration = new Integration(configuration, accounts, "baseline/general", inboundFrames,
					profileResolver, listenerFactory, warnings, eventTasks);
			Guild guild = null;
			JDA jda = null;

			assertSame(components, integration.createListenerComponents(guild, jda));
			assertSame(accounts, receivedContext.get().accounts());
			assertSame(configuration, receivedContext.get().configuration());
			assertSame(inboundFrames, receivedInboundFrames.get());
			assertSame(profileResolver, receivedProfileResolver.get());
			assertSame(jda, receivedJda.get());
		}
	}
}