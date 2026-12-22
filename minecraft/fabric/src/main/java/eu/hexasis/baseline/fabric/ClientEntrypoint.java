package eu.hexasis.baseline.fabric;

import eu.hexasis.baseline.client.chat.DiscordGuildEmojiRegistry;
import eu.hexasis.baseline.client.connection.MentionSuggestionsReceiver;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class ClientEntrypoint implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(MentionSuggestionsPayload.TYPE,
				(payload, context) -> context.client().execute(
						() -> MentionSuggestionsReceiver.receive(payload.result())));
		ClientPlayNetworking.registerGlobalReceiver(DiscordEmojiSnapshotPayload.TYPE,
				(payload, context) -> context.client().execute(
						() -> DiscordGuildEmojiRegistry.replaceSnapshot(payload.emojis())));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> DiscordGuildEmojiRegistry.clear());
	}
}