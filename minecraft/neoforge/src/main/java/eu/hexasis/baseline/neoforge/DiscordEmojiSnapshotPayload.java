package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record DiscordEmojiSnapshotPayload(List<BaselineDiscordEmoji> emojis) implements CustomPacketPayload {
	public static final Type<DiscordEmojiSnapshotPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath("baseline", "discord_emoji_snapshot"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DiscordEmojiSnapshotPayload> STREAM_CODEC =
			StreamCodec.of(DiscordEmojiSnapshotPayload::write, DiscordEmojiSnapshotPayload::read);

	public DiscordEmojiSnapshotPayload {
		if (emojis == null || emojis.size() > BaselineProtocol.MAX_DISCORD_EMOJI_COUNT) {
			throw new IllegalArgumentException("Discord emoji snapshot exceeds the supported size");
		}
		emojis = List.copyOf(emojis);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	private static void write(RegistryFriendlyByteBuf buffer, DiscordEmojiSnapshotPayload payload) {
		buffer.writeVarInt(payload.emojis().size());
		for (BaselineDiscordEmoji emoji : payload.emojis()) {
			buffer.writeUtf(emoji.name(), 32);
			buffer.writeUtf(emoji.id(), 20);
			buffer.writeBoolean(emoji.animated());
		}
	}

	private static DiscordEmojiSnapshotPayload read(RegistryFriendlyByteBuf buffer) {
		int emojiCount = buffer.readVarInt();
		if (emojiCount < 0 || emojiCount > BaselineProtocol.MAX_DISCORD_EMOJI_COUNT) {
			throw new IllegalArgumentException("Discord emoji count is outside the supported range");
		}
		List<BaselineDiscordEmoji> emojis = new ArrayList<>(emojiCount);
		for (int index = 0; index < emojiCount; index++) {
			emojis.add(new BaselineDiscordEmoji(buffer.readUtf(32), buffer.readUtf(20), buffer.readBoolean()));
		}
		return new DiscordEmojiSnapshotPayload(emojis);
	}
}