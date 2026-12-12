package eu.hexasis.baseline.protocol;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

public record BaselineImageUploadChunk(
		UUID uploadId,
		int chunkIndex,
		int chunkCount,
		int totalByteLength,
		String fileName,
		String contentType,
		String caption,
		byte[] data) {
	public static final int MAX_CHUNK_BYTES = 16 * 1024;

	public BaselineImageUploadChunk {
		Objects.requireNonNull(uploadId, "uploadId");
		Objects.requireNonNull(data, "data");
		data = Arrays.copyOf(data, data.length);
		BaselineImageUploadValidator.validateFileMetadata(fileName, contentType, caption, totalByteLength);
		int expectedChunkCount = (totalByteLength + MAX_CHUNK_BYTES - 1) / MAX_CHUNK_BYTES;
		if (chunkCount != expectedChunkCount || chunkIndex < 0 || chunkIndex >= chunkCount) {
			throw new IllegalArgumentException("Image upload chunk index or count is invalid");
		}
		int expectedChunkLength = Math.min(MAX_CHUNK_BYTES, totalByteLength - chunkIndex * MAX_CHUNK_BYTES);
		if (data.length != expectedChunkLength) {
			throw new IllegalArgumentException("Image upload chunk length is invalid");
		}
	}

	@Override
	public byte[] data() {
		return Arrays.copyOf(data, data.length);
	}
}