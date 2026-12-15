package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.managers.channel.concrete.VoiceChannelManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StatusManagerTest {
	@Test
	@Tag("TestID=VCS-UT-DIS-001")
	void renamesExistingStatusChannelWhenServerDisplayNameChanges() {
		String channelId = "123456789012345678";
		String categoryId = "234567890123456789";
		AtomicReference<String> channelName = new AtomicReference<>("🔴﹒Old Name");
		AtomicReference<String> channelStatus = new AtomicReference<>("Offline");
		AtomicReference<Map<String, String>> serverNames = new AtomicReference<>(Map.of("survival", "Old Name"));
		VoiceChannelManager channelManager = proxy(VoiceChannelManager.class, (ignored, method, arguments) -> {
			if (method.getName().equals("setName")) {
				channelName.set((String) arguments[0]);
				channelStatus.set("Connecting");
				return ignored;
			}
			return null;
		});
		VoiceChannel channel = proxy(VoiceChannel.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> channelId;
			case "getName" -> channelName.get();
			case "getParentCategoryId" -> categoryId;
			case "getManager" -> channelManager;
			case "getStatus" -> channelStatus.get();
			case "modifyStatus" -> {
				channelStatus.set((String) arguments[0]);
				yield proxy(method.getReturnType(), (action, actionMethod, actionArguments) -> null);
			}
			default -> null;
		});
		Category category = proxy(Category.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> categoryId;
			case "getVoiceChannels" -> List.of(channel);
			default -> null;
		});
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getVoiceChannelById" -> channel;
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "serverDisplayNames" -> serverNames.get();
			case "discordStatusChannels" -> Map.of("survival", channelId);
			default -> null;
		});
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		StatusManager statusManager = new StatusManager(accounts, new Warnings(configuration), guild, category);

		statusManager.start();
		statusManager.markOnline("survival", "Old Name");
		serverNames.set(Map.of("survival", "New Name"));
		statusManager.synchronize();

		assertEquals("🟢﹒New Name", channelName.get());
		statusManager.close();
	}

	@Test
	@Tag("TestID=VCS-UT-DIS-002")
	void synchronizesStatusCategoryWhenServersAreAddedRenamedAndRemoved() {
		String channelId = "123456789012345678";
		String categoryId = "234567890123456789";
		AtomicReference<Map<String, String>> serverNames = new AtomicReference<>(Map.of());
		Map<String, String> statusMappings = new HashMap<>();
		Map<String, VoiceChannel> guildChannels = new HashMap<>();
		AtomicReference<String> channelName = new AtomicReference<>();
		AtomicReference<String> channelStatus = new AtomicReference<>();
		AtomicInteger deletedChannels = new AtomicInteger();
		Category category = proxy(Category.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> categoryId;
			case "getVoiceChannels" -> List.copyOf(guildChannels.values());
			default -> null;
		});
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getVoiceChannelById" -> guildChannels.get(arguments[0]);
			case "createVoiceChannel" -> proxy(method.getReturnType(), (action, actionMethod, actionArguments) -> {
				if (actionMethod.getName().equals("complete")) {
					channelName.set((String) arguments[0]);
					channelStatus.set(null);
					VoiceChannel channel = statusChannelProxy(channelId, categoryId, channelName, channelStatus,
							() -> {
								deletedChannels.incrementAndGet();
								guildChannels.remove(channelId);
							});
					guildChannels.put(channelId, channel);
					return channel;
				}
				return action;
			});
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "serverDisplayNames" -> serverNames.get();
			case "discordStatusChannels" -> Map.copyOf(statusMappings);

			case "setDiscordStatusChannel" -> {
				statusMappings.put((String) arguments[0], (String) arguments[1]);
				yield null;
			}
			case "removeDiscordStatusChannel" -> {
				statusMappings.remove(arguments[0]);
				yield null;
			}
			default -> null;
		});
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		StatusManager statusManager = new StatusManager(accounts, new Warnings(configuration), guild, category);

		statusManager.start();
		serverNames.set(Map.of("survival", "Old Name"));
		statusManager.synchronize();
		assertEquals("🔴﹒Old Name", channelName.get());
		assertEquals(Map.of("survival", channelId), statusMappings);
		statusManager.update("survival", "Old Name", 60, 2, 20);
		String onlineStatus = channelStatus.get();

		serverNames.set(Map.of("survival", "New Name"));
		statusManager.synchronize();
		assertEquals("🟢﹒New Name", channelName.get());
		assertEquals(onlineStatus, channelStatus.get());
		statusManager.update("survival", "Old Name", 61, 3, 20);
		assertEquals("🟢﹒New Name", channelName.get());

		serverNames.set(Map.of());
		statusManager.synchronize();
		assertTrue(statusMappings.isEmpty());
		assertFalse(guildChannels.containsKey(channelId));
		assertEquals(1, deletedChannels.get());
		statusManager.close();
	}

	@Test
	@Tag("TestID=VCS-UT-STS-001")
	void recreatesDeletedStatusChannelDuringScheduledReconciliation() throws Exception {
		String oldChannelId = "123456789012345678";
		String newChannelId = "123456789012345679";
		String categoryId = "234567890123456789";
		Map<String, VoiceChannel> guildChannels = new HashMap<>();
		Map<String, String> statusMappings = new HashMap<>(Map.of("survival", oldChannelId));
		AtomicReference<String> oldChannelName = new AtomicReference<>("🔴﹒Survival");
		AtomicReference<String> oldChannelStatus = new AtomicReference<>("Offline");
		VoiceChannel oldChannel = statusChannelProxy(oldChannelId, categoryId,
				oldChannelName, oldChannelStatus, () -> guildChannels.remove(oldChannelId));
		guildChannels.put(oldChannelId, oldChannel);
		CountDownLatch replacementCreated = new CountDownLatch(1);
		Category category = proxy(Category.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> categoryId;
			case "getVoiceChannels" -> List.copyOf(guildChannels.values());
			default -> null;
		});
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getVoiceChannelById" -> guildChannels.get(arguments[0]);
			case "createVoiceChannel" -> proxy(method.getReturnType(), (action, actionMethod, actionArguments) -> {
				if (actionMethod.getName().equals("complete")) {
					AtomicReference<String> channelName = new AtomicReference<>((String) arguments[0]);
					AtomicReference<String> channelStatus = new AtomicReference<>("Offline");
					VoiceChannel channel = statusChannelProxy(newChannelId, categoryId,
							channelName, channelStatus, () -> guildChannels.remove(newChannelId));
					guildChannels.put(newChannelId, channel);
					replacementCreated.countDown();
					return channel;
				}
				return action;
			});
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "serverDisplayNames" -> Map.of("survival", "Survival");
			case "discordStatusChannels" -> Map.copyOf(statusMappings);
			case "setDiscordStatusChannel" -> {
				statusMappings.put((String) arguments[0], (String) arguments[1]);
				yield null;
			}
			default -> null;
		});
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		StatusManager statusManager = new StatusManager(accounts, new Warnings(configuration), guild, category,
				Duration.ofMillis(20));
		try {
			statusManager.start();
			guildChannels.remove(oldChannelId);

			assertTrue(replacementCreated.await(2, TimeUnit.SECONDS));
			assertEquals(newChannelId, statusMappings.get("survival"));
			assertTrue(guildChannels.containsKey(newChannelId));
		} finally {
			statusManager.close();
		}
	}

	private static VoiceChannel statusChannelProxy(String channelId, String categoryId,
			AtomicReference<String> channelName, AtomicReference<String> channelStatus, Runnable delete) {
		VoiceChannelManager manager = proxy(VoiceChannelManager.class, (ignored, method, arguments) -> {
			if (method.getName().equals("setName")) {
				channelName.set((String) arguments[0]);
				return ignored;
			}
			return null;
		});
		return proxy(VoiceChannel.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> channelId;
			case "getName" -> channelName.get();
			case "getParentCategoryId" -> categoryId;
			case "getManager" -> manager;
			case "getStatus" -> channelStatus.get();
			case "modifyStatus", "delete" -> proxy(method.getReturnType(), (action, actionMethod, actionArguments) -> {
				if (actionMethod.getName().equals("queue")) {
					if (method.getName().equals("modifyStatus")) {
						channelStatus.set((String) arguments[0]);
					} else {
						delete.run();
					}
				}
				return null;
			});
			default -> null;
		});
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
	}
}