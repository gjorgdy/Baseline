package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineServerStatus;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.managers.channel.concrete.TextChannelManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatChannelTopicManagerTest {
	@Test
	@Tag("TestID=VCS-UT-TOP-001")
	void updatesAllMappedChannelsInTheServerScopeAndShowsPlayerState() {
		String firstChannelId = "123456789012345678";
		String secondChannelId = "234567890123456789";
		String otherServerChannelId = "345678901234567890";
		String globalChannelId = "456789012345678901";
		AtomicReference<String> firstTopic = new AtomicReference<>("Survival rules ⠀⠀|⠀⠀Previous status");
		AtomicReference<String> secondTopic = new AtomicReference<>("Welcome");
		AtomicReference<String> otherServerTopic = new AtomicReference<>("Other server");
		AtomicReference<String> globalTopic = new AtomicReference<>("Network");
		Map<String, TextChannel> channels = Map.of(
				firstChannelId, textChannel(firstChannelId, firstTopic),
				secondChannelId, textChannel(secondChannelId, secondTopic),
				otherServerChannelId, textChannel(otherServerChannelId, otherServerTopic),
				globalChannelId, textChannel(globalChannelId, globalTopic));
		Guild guild = proxy(Guild.class, (ignored, method, arguments) ->
				method.getName().equals("getTextChannelById") ? channels.get(arguments[0]) : null);
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "globalServerId" -> "baseline";
			case "serverDisplayNames" -> Map.of("survival", "Survival", "creative", "Creative");
			case "discordChannelMappings" -> Map.of(
					"survival/general", new AccountStore.ChannelMapping(firstChannelId, null, null),
					"survival/staff", new AccountStore.ChannelMapping(secondChannelId, null, null),
					"creative/general", new AccountStore.ChannelMapping(otherServerChannelId, null, null),
					"*/network", new AccountStore.ChannelMapping(globalChannelId, null, null));
			default -> null;
		});
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		ChatChannelTopicManager manager = new ChatChannelTopicManager(
				accounts, new Warnings(configuration), guild, "baseline/general");
		manager.synchronize();

		manager.update(new BaselineServerStatus("survival", "Survival", 3_600, 20, List.of(
				new BaselineServerStatus.Player(new UUID(0, 1), "Alex"),
				new BaselineServerStatus.Player(new UUID(0, 2), "Sam"))));

		assertEquals("Survival rules ⠀⠀|⠀⠀Online: Alex, Sam", firstTopic.get());
		assertEquals("Welcome ⠀⠀|⠀⠀Online: Alex, Sam", secondTopic.get());
		assertTrue(otherServerTopic.get().startsWith("Other server ⠀⠀|⠀⠀Server was last online "));
		assertEquals("Network", globalTopic.get());

		manager.update(new BaselineServerStatus("survival", "Survival", 3_600, 20, List.of()));
		assertEquals("Survival rules ⠀⠀|⠀⠀The server is sleeping", firstTopic.get());

		manager.markOffline("survival", System.currentTimeMillis() - 120_000);
		assertEquals("Survival rules ⠀⠀|⠀⠀Server was last online 2 minutes ago", firstTopic.get());
		assertTrue(otherServerTopic.get().startsWith("Other server ⠀⠀|⠀⠀Server was last online "));
		manager.close();
	}

	@Test
	@Tag("TestID=VCS-UT-TOP-002")
	void replacesTheTopicSuffixAndHonorsDiscordTopicLength() {
		assertEquals("Server info ⠀⠀|⠀⠀Online: Alex",
				ChatChannelTopicManager.formatTopic("Server info ⠀⠀|⠀⠀Old status", "Online: Alex"));
		assertEquals("Server info ⠀⠀|⠀⠀The server is sleeping",
				ChatChannelTopicManager.formatTopic("Server info", "The server is sleeping"));
		assertTrue(ChatChannelTopicManager.formatTopic("x".repeat(1_024), "The server is sleeping").length() <= 1_024);
	}

	@Test
	@Tag("TestID=VCS-UT-TOP-003")
	void formatsElapsedOfflineTimeInHumanReadableUnits() {
		long now = 10_000_000;
		assertEquals("less than a minute ago", ChatChannelTopicManager.formatTimespanAgo(now - 30_000, now));
		assertEquals("2 minutes ago", ChatChannelTopicManager.formatTimespanAgo(now - 120_000, now));
		assertEquals("3 hours ago", ChatChannelTopicManager.formatTimespanAgo(now - 3 * 3_600_000, now));
		assertEquals("2 days ago", ChatChannelTopicManager.formatTimespanAgo(now - 2 * 86_400_000, now));
	}

	private static TextChannel textChannel(String channelId, AtomicReference<String> topic) {
		AtomicReference<String> requestedTopic = new AtomicReference<>();
		TextChannelManager manager = proxy(TextChannelManager.class, (channelManager, method, arguments) -> {
			if (method.getName().equals("setTopic")) {
				requestedTopic.set((String) arguments[0]);
				return channelManager;
			}
			if (method.getName().equals("queue")) {
				topic.set(requestedTopic.get());
			}
			return null;
		});
		return proxy(TextChannel.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> channelId;
			case "getTopic" -> topic.get();
			case "getManager" -> manager;
			default -> null;
		});
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
	}
}