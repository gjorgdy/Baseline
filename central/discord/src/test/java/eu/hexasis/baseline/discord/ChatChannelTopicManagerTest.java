package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineServerStatus;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.managers.channel.concrete.TextChannelManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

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
				switch (method.getName()) {
					case "getTextChannelById" -> channels.get(arguments[0]);
					case "getSelfMember" -> memberWithTopicPermission(true);
					default -> null;
				});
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
		assertEquals("Other server ⠀⠀|⠀⠀Server is offline", otherServerTopic.get());
		assertEquals("Network", globalTopic.get());

		manager.update(new BaselineServerStatus("survival", "Survival", 3_600, 20, List.of()));
		assertEquals("Survival rules ⠀⠀|⠀⠀Online: -", firstTopic.get());

		manager.markOffline("survival", 1_700_000_000_123L);
		assertEquals("Survival rules ⠀⠀|⠀⠀Server was last online <t:1700000000:R>", firstTopic.get());
		assertEquals("Other server ⠀⠀|⠀⠀Server is offline", otherServerTopic.get());
		manager.close();
	}

	@Test
	@Tag("TestID=VCS-UT-TOP-006")
	void reappliesOfflineStatusWhenTheChannelTopicHasRevertedToAnOldOnlineStatus() {
		String channelId = "123456789012345678";
		AtomicReference<String> topic = new AtomicReference<>("Welcome");
		TextChannel channel = textChannel(channelId, topic);
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getTextChannelById" -> channel;
			case "getSelfMember" -> memberWithTopicPermission(true);
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "globalServerId" -> "baseline";
			case "serverDisplayNames" -> Map.of("survival", "Survival");
			case "discordChannelMappings" -> Map.of("survival/general",
					new AccountStore.ChannelMapping(channelId, null, null));
			default -> null;
		});
		ChatChannelTopicManager manager = new ChatChannelTopicManager(accounts,
				new Warnings(new Configuration(false, null, null, Set.of(), null, null)), guild, "baseline/general");
		manager.synchronize();
		manager.update(new BaselineServerStatus("survival", "Survival", 3_600, 20,
				List.of(new BaselineServerStatus.Player(new UUID(0, 1), "Alex"))));
		manager.markOffline("survival", 1_700_000_000_123L);
		topic.set("Welcome ⠀⠀|⠀⠀Online: Alex");

		manager.synchronize();

		assertEquals("Welcome ⠀⠀|⠀⠀Server was last online <t:1700000000:R>", topic.get());
		manager.close();
	}

	@Test
	@Tag("TestID=VCS-UT-TOP-005")
	void repairsTheTopicWhenAnOlderDiscordEditCompletesAfterANewerPlayerStatus() {
		String channelId = "123456789012345678";
		AtomicReference<String> topic = new AtomicReference<>("Welcome ⠀⠀|⠀⠀The server is sleeping");
		List<Runnable> queuedTopicUpdates = new ArrayList<>();
		TextChannel channel = deferredTextChannel(channelId, topic, queuedTopicUpdates);
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getTextChannelById" -> channel;
			case "getSelfMember" -> memberWithTopicPermission(true);
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "globalServerId" -> "baseline";
			case "serverDisplayNames" -> Map.of("survival", "Survival");
			case "discordChannelMappings" -> Map.of("survival/general",
					new AccountStore.ChannelMapping(channelId, null, null));
			default -> null;
		});
		ChatChannelTopicManager manager = new ChatChannelTopicManager(accounts,
				new Warnings(new Configuration(false, null, null, Set.of(), null, null)), guild, "baseline/general");
		manager.synchronize();
		queuedTopicUpdates.removeFirst().run();
		manager.markOnline("survival");
		manager.update(new BaselineServerStatus("survival", "Survival", 3_600, 20,
				List.of(new BaselineServerStatus.Player(new UUID(0, 1), "Alex"))));

		queuedTopicUpdates.remove(1).run();
		queuedTopicUpdates.removeFirst().run();
		assertEquals("Welcome ⠀⠀|⠀⠀Online: -", topic.get());
		assertEquals(1, queuedTopicUpdates.size());
		queuedTopicUpdates.removeFirst().run();

		assertEquals("Welcome ⠀⠀|⠀⠀Online: Alex", topic.get());
		manager.close();
	}

	@Test
	@Tag("TestID=VCS-UT-TOP-004")
	void reportsMissingManageChannelPermissionInsteadOfAttemptingTopicEdit() {
		String channelId = "123456789012345678";
		AtomicReference<String> topic = new AtomicReference<>("Welcome");
		AtomicBoolean canManageTopic = new AtomicBoolean(false);
		TextChannel channel = textChannel(channelId, topic);
		Member botMember = memberWithTopicPermission(canManageTopic);
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getTextChannelById" -> channel;
			case "getSelfMember" -> botMember;
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "globalServerId" -> "baseline";
			case "serverDisplayNames" -> Map.of("survival", "Survival");
			case "discordChannelMappings" -> Map.of("survival/general",
					new AccountStore.ChannelMapping(channelId, null, null));
			default -> null;
		});
		Warnings warnings = new Warnings(new Configuration(false, null, null, Set.of(), null, null));
		ChatChannelTopicManager manager = new ChatChannelTopicManager(accounts, warnings, guild, "baseline/general");
		manager.synchronize();

		BaselineServerStatus status = new BaselineServerStatus("survival", "Survival", 3_600, 20,
				List.of(new BaselineServerStatus.Player(new UUID(0, 1), "Alex")));
		manager.update(status);
		manager.update(status);

		assertEquals("Welcome", topic.get());
		assertEquals(1, warnings.recentDiagnostics().size());
		assertTrue(warnings.recentDiagnostics().getFirst().message().contains("Manage Channels"));

		canManageTopic.set(true);
		manager.update(status);

		assertEquals("Welcome ⠀⠀|⠀⠀Online: Alex", topic.get());
	}

	@Test
	@Tag("TestID=VCS-UT-TOP-002")
	void replacesTheTopicSuffixAndHonorsDiscordTopicLength() {
		assertEquals("Server info ⠀⠀|⠀⠀Online: Alex",
				ChatChannelTopicManager.formatTopic("Server info ⠀⠀|⠀⠀Old status", "Online: Alex"));
		assertEquals("Server info ⠀⠀|⠀⠀Online: -",
				ChatChannelTopicManager.formatTopic("Server info", "Online: -"));
		assertTrue(ChatChannelTopicManager.formatTopic("x".repeat(1_024), "Online: -").length() <= 1_024);
	}

	@Test
	@Tag("TestID=VCS-UT-TOP-003")
	void formatsDiscordRelativeTimestampsInWholeUnixSeconds() {
		assertEquals("<t:1700000000:R>",
				ChatChannelTopicManager.formatDiscordRelativeTimestamp(1_700_000_000_999L));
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

	private static TextChannel deferredTextChannel(
			String channelId, AtomicReference<String> topic, List<Runnable> queuedTopicUpdates) {
		AtomicReference<String> requestedTopic = new AtomicReference<>();
		TextChannelManager manager = proxy(TextChannelManager.class, (channelManager, method, arguments) -> {
			if (method.getName().equals("setTopic")) {
				requestedTopic.set((String) arguments[0]);
				return channelManager;
			}
			if (method.getName().equals("queue")) {
				String topicToSet = requestedTopic.get();
				@SuppressWarnings("unchecked")
				Consumer<Object> successCallback = (Consumer<Object>) arguments[0];
				queuedTopicUpdates.add(() -> {
					topic.set(topicToSet);
					successCallback.accept(null);
				});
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

	private static Member memberWithTopicPermission(boolean canManageTopic) {
		return memberWithTopicPermission(new AtomicBoolean(canManageTopic));
	}

	private static Member memberWithTopicPermission(AtomicBoolean canManageTopic) {
		return proxy(Member.class, (ignored, method, arguments) ->
				method.getName().equals("hasPermission")
						&& Arrays.stream((Permission[]) arguments[arguments.length - 1])
								.anyMatch(permission -> permission == Permission.MANAGE_CHANNEL)
						&& canManageTopic.get());
	}
}