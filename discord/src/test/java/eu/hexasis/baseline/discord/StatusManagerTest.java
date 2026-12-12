package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.managers.channel.concrete.VoiceChannelManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class StatusManagerTest {
	@Test
	@Tag("TestID=VCS-UT-DIS-001")
	void renamesExistingStatusChannelWhenServerDisplayNameChanges() {
		String channelId = "123456789012345678";
		String categoryId = "234567890123456789";
		AtomicReference<String> channelName = new AtomicReference<>("🔴﹒Old Name");
		AtomicReference<String> channelStatus = new AtomicReference<>("Offline");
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
			case "serverDisplayNames" -> Map.of("survival", "Old Name");
			case "discordStatusChannels" -> Map.of("survival", channelId);
			default -> null;
		});
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		StatusManager statusManager = new StatusManager(accounts, new Warnings(configuration), guild, category);

		statusManager.start();
		statusManager.markOnline("survival", "New Name");

		assertEquals("🟢﹒New Name", channelName.get());
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
	}
}