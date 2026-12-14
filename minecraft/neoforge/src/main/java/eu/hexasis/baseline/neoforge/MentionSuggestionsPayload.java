package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record MentionSuggestionsPayload(UUID requestId, List<BaselineMentionSuggestion> suggestions)
		implements CustomPacketPayload {
	public static final Type<MentionSuggestionsPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath("baseline", "mention_suggestions"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MentionSuggestionsPayload> STREAM_CODEC =
			StreamCodec.of(MentionSuggestionsPayload::write, MentionSuggestionsPayload::read);

	public MentionSuggestionsPayload {
		suggestions = new BaselineMentionSuggestions(requestId, suggestions).suggestions();
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public BaselineMentionSuggestions result() {
		return new BaselineMentionSuggestions(requestId, suggestions);
	}

	private static void write(RegistryFriendlyByteBuf buffer, MentionSuggestionsPayload payload) {
		buffer.writeUUID(payload.requestId());
		buffer.writeVarInt(payload.suggestions().size());
		for (BaselineMentionSuggestion suggestion : payload.suggestions()) {
			buffer.writeUUID(suggestion.accountId());
			buffer.writeUtf(suggestion.displayName(), BaselineProtocol.MAX_MENTION_DISPLAY_NAME_LENGTH);
		}
	}

	private static MentionSuggestionsPayload read(RegistryFriendlyByteBuf buffer) {
		UUID requestId = buffer.readUUID();
		int suggestionCount = buffer.readVarInt();
		if (suggestionCount < 0 || suggestionCount > BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT) {
			throw new IllegalArgumentException("Mention suggestion count is outside the supported range");
		}
		List<BaselineMentionSuggestion> suggestions = new ArrayList<>(suggestionCount);
		for (int index = 0; index < suggestionCount; index++) {
			suggestions.add(new BaselineMentionSuggestion(
					buffer.readUUID(), buffer.readUtf(BaselineProtocol.MAX_MENTION_DISPLAY_NAME_LENGTH)));
		}
		return new MentionSuggestionsPayload(requestId, suggestions);
	}
}