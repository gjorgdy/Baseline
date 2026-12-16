package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineImageUploadCodecTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final byte[] PNG_BYTES = {
			(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A
	};

	@Test
	@Tag("TestID=VCS-UT-IMG-001")
	void roundTripsMetadataAndImageBytes() {
		BaselineImageUploadMetadata metadata = metadata("survival/general", "screenshot.png", "image/png", "Hi", PNG_BYTES.length);
		BaselineImageUpload upload = new BaselineImageUpload(metadata, PNG_BYTES);

		BaselineImageUpload decoded = BaselineImageUploadCodec.decode(BaselineImageUploadCodec.encode(upload));

		assertEquals(metadata, decoded.metadata());
		assertArrayEquals(PNG_BYTES, decoded.imageBytes());
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-002")
	void rejectsPathLikeFileNames() {
		assertThrows(IllegalArgumentException.class,
				() -> metadata("survival/general", "../screenshot.png", "image/png", null, PNG_BYTES.length));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-003")
	void rejectsUnsupportedContentTypes() {
		assertThrows(IllegalArgumentException.class,
				() -> metadata("survival/general", "screenshot.svg", "image/svg+xml", null, PNG_BYTES.length));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-004")
	void rejectsImagesLargerThanTheConfiguredLimit() {
		assertThrows(IllegalArgumentException.class,
				() -> metadata("survival/general", "screenshot.png", "image/png",
						null, BaselineImageUploadValidator.MAX_IMAGE_BYTES + 1));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-005")
	void rejectsImageBytesWhoseSignatureDoesNotMatchTheDeclaredType() {
		BaselineImageUploadMetadata metadata = metadata(
				"survival/general", "screenshot.png", "image/png", null, PNG_BYTES.length);
		assertThrows(IllegalArgumentException.class,
				() -> new BaselineImageUpload(metadata, new byte[PNG_BYTES.length]));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-006")
	void rejectsTruncatedBinaryFrames() {
		assertThrows(IllegalArgumentException.class,
				() -> BaselineImageUploadCodec.decode(ByteBuffer.wrap(new byte[] {'B', 'I', 'M', 'G'})));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-007")
	void requiresAValidatedMinecraftPlayerIdentity() {
		BaselineUser userWithoutMinecraftLink = new BaselineUser(PLAYER_ID, "Alex", Map.of());
		assertThrows(IllegalArgumentException.class,
				() -> new BaselineImageUploadMetadata(
						"survival/general", userWithoutMinecraftLink, "screenshot.png", "image/png", null, PNG_BYTES.length));
	}

	@Test
	@Tag("TestID=VCS-UT-IMG-008")
	void computesTheMaximumFrameSizeFromSharedBounds() {
		int maximumFrameSize = BaselineImageUploadValidator.frameLength(
				BaselineImageUploadValidator.MAX_HEADER_BYTES, BaselineImageUploadValidator.MAX_IMAGE_BYTES);

		assertEquals(BaselineImageUploadValidator.MAX_FRAME_BYTES, maximumFrameSize);
		assertTrue(BaselineImageUploadValidator.isWithinMaximumFrameSize(maximumFrameSize));
		assertFalse(BaselineImageUploadValidator.isWithinMaximumFrameSize(maximumFrameSize + 1));
		assertThrows(IllegalArgumentException.class,
				() -> BaselineImageUploadValidator.frameLength(
						BaselineImageUploadValidator.MAX_HEADER_BYTES + 1,
						BaselineImageUploadValidator.MAX_IMAGE_BYTES));
	}

	private static BaselineImageUploadMetadata metadata(
			String channel, String fileName, String contentType, String caption, int byteLength) {
		BaselineUser user = new BaselineUser(PLAYER_ID, "Alex", Map.of("minecraft", PLAYER_ID.toString()));
		return new BaselineImageUploadMetadata(channel, user, fileName, contentType, caption, byteLength);
	}
}