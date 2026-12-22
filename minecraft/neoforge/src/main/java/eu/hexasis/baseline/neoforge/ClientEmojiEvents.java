package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.client.chat.DiscordGuildEmojiRegistry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid = Entrypoint.MOD_ID, value = Dist.CLIENT)
public final class ClientEmojiEvents {
	private ClientEmojiEvents() {
	}

	@SubscribeEvent
	public static void clearGuildEmojisOnDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
		DiscordGuildEmojiRegistry.clear();
	}
}