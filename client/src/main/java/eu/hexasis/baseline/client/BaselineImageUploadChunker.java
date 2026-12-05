package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class BaselineImageUploadChunker {
	private BaselineImageUploadChunker() {
	}

	public static List<BaselineImageUploadChunk> split(
			String fileName, String contentType, String caption, byte[] imageBytes) {
		if (imageBytes == null) {
			throw new IllegalArgumentException("Image data is missing");
		}
		BaselineProtocol.validateImageFileMetadata(fileName, contentType, caption, imageBytes.length);
		BaselineProtocol.validateImageSignature(contentType, imageBytes);
		UUID uploadId = UUID.randomUUID();
		int chunkCount = (imageBytes.length + BaselineImageUploadChunk.MAX_CHUNK_BYTES - 1)
				/ BaselineImageUploadChunk.MAX_CHUNK_BYTES;
		List<BaselineImageUploadChunk> chunks = new ArrayList<>(chunkCount);
		for (int index = 0; index < chunkCount; index++) {
			int start = index * BaselineImageUploadChunk.MAX_CHUNK_BYTES;
			int end = Math.min(imageBytes.length, start + BaselineImageUploadChunk.MAX_CHUNK_BYTES);
			chunks.add(new BaselineImageUploadChunk(
					uploadId, index, chunkCount, imageBytes.length, fileName, contentType, caption,
					Arrays.copyOfRange(imageBytes, start, end)));
		}
		return List.copyOf(chunks);
	}
}