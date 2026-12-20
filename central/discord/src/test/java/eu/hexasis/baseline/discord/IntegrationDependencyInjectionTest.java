package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.OnlineStatus;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.GatewayPingEvent;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class IntegrationDependencyInjectionTest {
	@Test
	@Tag("TestID=VCS-UT-DIS-003")
	void recordsTheTimeOfDiscordGatewayHeartbeatUpdates() {
		JDA jda = proxy(JDA.class, (proxy, method, arguments) -> switch (method.getName()) {
			case "getGatewayPing", "getResponseTotal" -> 42L;
			default -> null;
		});
		GatewayHeartbeatListener listener = new GatewayHeartbeatListener();
		assertNull(listener.lastHeartbeatAtMillis());
		long heartbeatWindowStart = System.currentTimeMillis();

		listener.onGatewayPing(new GatewayPingEvent(jda, -1));

		assertTrue(listener.lastHeartbeatAtMillis() >= heartbeatWindowStart);
	}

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

	@Test
	@Tag("TestID=VCS-UT-DIS-002")
	void onlineUserCountIncludesTheConnectedBotItself() throws ReflectiveOperationException {
		Configuration configuration = new Configuration(false, null, "123456789012345678", Set.of(), null, null);
		AccountStore accounts = (AccountStore) Proxy.newProxyInstance(
				AccountStore.class.getClassLoader(), new Class<?>[] {AccountStore.class}, (proxy, method, arguments) -> null);
		Warnings warnings = new Warnings(configuration);
		JDA jda = proxy(JDA.class, (proxy, method, arguments) -> switch (method.getName()) {
			case "getStatus" -> JDA.Status.CONNECTED;
			case "getGuildById" -> onlineGuild();
			default -> null;
		});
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
		DiscordListenerFactory listenerFactory = (context, frames, resolver, activeJda) -> null;
		try (EventTaskExecutor eventTasks = new EventTaskExecutor(warnings)) {
			Integration integration = new Integration(configuration, accounts, "baseline/general", ignored -> { },
					profileResolver, listenerFactory, warnings, eventTasks);
			var jdaField = Integration.class.getDeclaredField("jda");
			jdaField.setAccessible(true);
			jdaField.set(integration, jda);

			assertEquals(2, integration.onlineUserCount());
		}
	}

	private static Guild onlineGuild() {
		Member bot = member(true, OnlineStatus.ONLINE);
		Member onlineHuman = member(false, OnlineStatus.ONLINE);
		Member offlineHuman = member(false, OnlineStatus.OFFLINE);
		return proxy(Guild.class, (proxy, method, arguments) -> method.getName().equals("getMembers")
				? List.of(bot, onlineHuman, offlineHuman) : null);
	}

	private static Member member(boolean bot, OnlineStatus status) {
		User user = proxy(User.class, (proxy, method, arguments) -> method.getName().equals("isBot") ? bot : null);
		return proxy(Member.class, (proxy, method, arguments) -> switch (method.getName()) {
			case "getUser" -> user;
			case "getOnlineStatus" -> status;
			default -> null;
		});
	}

	private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
	}
}