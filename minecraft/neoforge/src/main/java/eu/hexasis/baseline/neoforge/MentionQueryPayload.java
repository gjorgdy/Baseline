package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record MentionQueryPayload(UUID requestId, String prefix) implements CustomPacketPayload {
	public static final Type<MentionQueryPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath("baseline", "mention_query"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MentionQueryPayload> STREAM_CODEC =
			StreamCodec.of(MentionQueryPayload::write, MentionQueryPayload::read);

	public MentionQueryPayload {
		new BaselineMentionQuery(requestId, prefix);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	private static void write(RegistryFriendlyByteBuf buffer, MentionQueryPayload payload) {
		buffer.writeUUID(payload.requestId());
		buffer.writeUtf(payload.prefix(), BaselineProtocol.MAX_MENTION_PREFIX_LENGTH);
	}

	private static MentionQueryPayload read(RegistryFriendlyByteBuf buffer) {
		return new MentionQueryPayload(buffer.readUUID(),
				buffer.readUtf(BaselineProtocol.MAX_MENTION_PREFIX_LENGTH));
	}
}