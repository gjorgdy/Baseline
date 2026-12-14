package eu.hexasis.baseline.fabric;

import eu.hexasis.baseline.client.connection.MentionSuggestionsReceiver;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class ClientEntrypoint implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(MentionSuggestionsPayload.TYPE,
				(payload, context) -> context.client().execute(
						() -> MentionSuggestionsReceiver.receive(payload.result())));
	}
}