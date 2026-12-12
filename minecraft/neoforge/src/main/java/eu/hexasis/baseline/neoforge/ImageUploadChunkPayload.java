package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineImageUploadValidator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record ImageUploadChunkPayload(BaselineImageUploadChunk chunk, boolean globalChannel)
		implements CustomPacketPayload {
	public static final Type<ImageUploadChunkPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath("baseline", "image_upload_chunk"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ImageUploadChunkPayload> STREAM_CODEC =
			StreamCodec.of(ImageUploadChunkPayload::write, ImageUploadChunkPayload::read);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	private static void write(RegistryFriendlyByteBuf buffer, ImageUploadChunkPayload payload) {
		BaselineImageUploadChunk chunk = payload.chunk();
		buffer.writeBoolean(payload.globalChannel());
		buffer.writeUUID(chunk.uploadId());
		buffer.writeVarInt(chunk.chunkIndex());
		buffer.writeVarInt(chunk.chunkCount());
		buffer.writeVarInt(chunk.totalByteLength());
		buffer.writeUtf(chunk.fileName(), BaselineImageUploadValidator.MAX_FILE_NAME_LENGTH);
		buffer.writeUtf(chunk.contentType(), 64);
		buffer.writeBoolean(chunk.caption() != null);
		if (chunk.caption() != null) {
			buffer.writeUtf(chunk.caption(), BaselineImageUploadValidator.MAX_CAPTION_LENGTH);
		}
		byte[] data = chunk.data();
		buffer.writeVarInt(data.length);
		buffer.writeBytes(data);
	}

	private static ImageUploadChunkPayload read(RegistryFriendlyByteBuf buffer) {
		boolean globalChannel = buffer.readBoolean();
		UUID uploadId = buffer.readUUID();
		int chunkIndex = buffer.readVarInt();
		int chunkCount = buffer.readVarInt();
		int totalByteLength = buffer.readVarInt();
		String fileName = buffer.readUtf(BaselineImageUploadValidator.MAX_FILE_NAME_LENGTH);
		String contentType = buffer.readUtf(64);
		String caption = buffer.readBoolean()
				? buffer.readUtf(BaselineImageUploadValidator.MAX_CAPTION_LENGTH) : null;
		int dataLength = buffer.readVarInt();
		if (dataLength < 1 || dataLength > BaselineImageUploadChunk.MAX_CHUNK_BYTES) {
			throw new IllegalArgumentException("Image upload chunk data length is invalid");
		}
		byte[] data = new byte[dataLength];
		buffer.readBytes(data);
		return new ImageUploadChunkPayload(new BaselineImageUploadChunk(
				uploadId, chunkIndex, chunkCount, totalByteLength, fileName, contentType, caption, data), globalChannel);
	}
}