package eu.hexasis.baseline.fabric;

import com.mojang.logging.LogUtils;
import eu.hexasis.baseline.client.mention.MentionDirectory;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.slf4j.Logger;

public final class ClientEntrypoint implements ClientModInitializer {
	private static final Logger LOGGER = LogUtils.getLogger();

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(MentionSyncPayload.TYPE, (payload, context) ->
				context.client().execute(() -> {
					try {
						MentionDirectory.acceptSnapshotFrame(payload.frame());
					} catch (IllegalArgumentException e) {
						LOGGER.warn("Ignoring malformed mention snapshot from the relay.", e);
					}
				}));
	}
}