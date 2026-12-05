package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineImageUploadAssemblerTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final BaselineUser PLAYER = new BaselineUser(
			PLAYER_ID, "Alex", Map.of("minecraft", PLAYER_ID.toString()));
	private static final String CHANNEL = "baseline/survival";

	@Test
	@Tag("TestID=VCS-UT-IMG-010")
	void reassemblesSequentialBoundedChunks() {
		byte[] imageBytes = imageBytes(BaselineImageUploadChunk.MAX_CHUNK_BYTES + 10);
		List<BaselineImageUploadChunk> chunks = BaselineImageUploadChunker.split(
				"screenshot.png", "image/png", "caption", imageBytes);
		BaselineImageUploadAssembler assembler = new BaselineImageUploadAssembler();

		assertEquals(2, chunks.size());
		assertFalse(assembler.accept(PLAYER_ID, PLAYER, CHANNEL, chunks.getFirst()).isPresent());
		Optional<BaselineImageUpload> completed = assembler.accept(PLAYER_ID, PLAYER, CHANNEL, chunks.getLast());

		assertEquals("caption", completed.orElseThrow().metadata().caption());
		assertArrayEquals(imageBytes, completed.orElseThrow().imageBytes());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-011")
	void rejectsOutOfOrderChunks() {
		List<BaselineImageUploadChunk> chunks = BaselineImageUploadChunker.split(
				"screenshot.png", "image/png", null,
				imageBytes(BaselineImageUploadChunk.MAX_CHUNK_BYTES + 10));
		BaselineImageUploadAssembler assembler = new BaselineImageUploadAssembler();

		assertThrows(IllegalArgumentException.class,
				() -> assembler.accept(PLAYER_ID, PLAYER, CHANNEL, chunks.getLast()));
		assertEquals(0, assembler.inProgressCount());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-012")
	void rejectsAPlayerIdentityThatDiffersFromTheConnectedPlayer() {
		BaselineImageUploadChunk firstChunk = BaselineImageUploadChunker.split(
				"screenshot.png", "image/png", null, imageBytes(10)).getFirst();

		assertThrows(IllegalArgumentException.class,
				() -> new BaselineImageUploadAssembler().accept(UUID.randomUUID(), PLAYER, CHANNEL, firstChunk));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-013")
	void expiresIncompleteUploads() throws InterruptedException {
		BaselineImageUploadChunk firstChunk = BaselineImageUploadChunker.split(
				"screenshot.png", "image/png", null,
				imageBytes(BaselineImageUploadChunk.MAX_CHUNK_BYTES + 10)).getFirst();
		BaselineImageUploadAssembler assembler = new BaselineImageUploadAssembler(1, 1_000_000);
		assembler.accept(PLAYER_ID, PLAYER, CHANNEL, firstChunk);

		Thread.sleep(10);

		assertEquals(0, assembler.inProgressCount());
	}

	private static byte[] imageBytes(int length) {
		byte[] bytes = new byte[length];
		byte[] pngSignature = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
		System.arraycopy(pngSignature, 0, bytes, 0, pngSignature.length);
		return bytes;
	}
}