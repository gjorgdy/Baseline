package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record MentionSyncPayload(String frame) implements CustomPacketPayload {
	public static final Type<MentionSyncPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath("baseline", "mention_sync"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MentionSyncPayload> STREAM_CODEC =
			StreamCodec.of(MentionSyncPayload::write, MentionSyncPayload::read);

	public MentionSyncPayload {
		if (frame == null || frame.length() > BaselineProtocol.MAX_FRAME_LENGTH) {
			throw new IllegalArgumentException("Mention sync frame is invalid or too long");
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	private static void write(RegistryFriendlyByteBuf buffer, MentionSyncPayload payload) {
		buffer.writeUtf(payload.frame(), BaselineProtocol.MAX_FRAME_LENGTH);
	}

	private static MentionSyncPayload read(RegistryFriendlyByteBuf buffer) {
		return new MentionSyncPayload(buffer.readUtf(BaselineProtocol.MAX_FRAME_LENGTH));
	}
}