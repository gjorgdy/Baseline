package eu.hexasis.baseline.protocol;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Shared metadata, image-signature, and binary-frame limits for image uploads. */
public final class BaselineImageUploadValidator {
	public static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
	public static final int MAX_HEADER_BYTES = 4096;
	public static final int MAX_FILE_NAME_LENGTH = 128;
	public static final int MAX_CAPTION_LENGTH = 2000;
	public static final int FRAME_PREFIX_LENGTH = Integer.BYTES + Byte.BYTES + Integer.BYTES;
	public static final int MAX_FRAME_BYTES = MAX_IMAGE_BYTES + MAX_HEADER_BYTES + FRAME_PREFIX_LENGTH;

	private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
			"image/png", "image/jpeg", "image/gif", "image/webp");
	private static final Pattern SAFE_FILE_NAME_PATTERN = Pattern.compile(
			"[A-Za-z0-9][A-Za-z0-9._-]{0," + (MAX_FILE_NAME_LENGTH - 1) + "}");

	private BaselineImageUploadValidator() {
	}

	/** Validates the channel, linked Minecraft user, and file metadata for an upload. */
	public static void validateUploadMetadata(
			String channel,
			BaselineUser user,
			String fileName,
			String contentType,
			String caption,
			int byteLength) {
		if (channel == null || channel.isBlank() || channel.length() > 256
				|| channel.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Image upload channel is invalid");
		}
		if (user == null || user.id() == null || user.minecraftUuid() == null) {
			throw new IllegalArgumentException("Image upload must identify a Minecraft player");
		}
		validateFileMetadata(fileName, contentType, caption, byteLength);
	}

	/** Validates filename, content type, extension, caption, and declared image size. */
	public static void validateFileMetadata(String fileName, String contentType, String caption, int byteLength) {
		if (fileName == null || fileName.length() > MAX_FILE_NAME_LENGTH
				|| !SAFE_FILE_NAME_PATTERN.matcher(fileName).matches()) {
			throw new IllegalArgumentException("Image upload filename is invalid");
		}
		if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
			throw new IllegalArgumentException("Image upload content type is not supported");
		}
		String extension = switch (contentType) {
			case "image/png" -> ".png";
			case "image/jpeg" -> ".jpg";
			case "image/gif" -> ".gif";
			case "image/webp" -> ".webp";
			default -> throw new IllegalArgumentException("Image upload content type is not supported");
		};
		if (!fileName.toLowerCase(Locale.ROOT).endsWith(extension)) {
			throw new IllegalArgumentException("Image upload filename extension does not match its content type");
		}
		if (caption != null && caption.length() > MAX_CAPTION_LENGTH) {
			throw new IllegalArgumentException("Image upload caption is too long");
		}
		if (byteLength < 1 || byteLength > MAX_IMAGE_BYTES) {
			throw new IllegalArgumentException("Image upload size is outside the allowed range");
		}
	}

	/** Validates metadata and signature together for a complete client-side image. */
	public static void validateImageData(String fileName, String contentType, String caption, byte[] imageBytes) {
		if (imageBytes == null) {
			throw new IllegalArgumentException("Image upload data is missing");
		}
		validateFileMetadata(fileName, contentType, caption, imageBytes.length);
		validateImageBytes(contentType, imageBytes.length, imageBytes);
	}

	/** Validates a complete image byte array against its declared length and content type. */
	public static void validateImageBytes(String contentType, int declaredByteLength, byte[] imageBytes) {
		if (imageBytes == null) {
			throw new IllegalArgumentException("Image upload data is missing");
		}
		validateImageLength(declaredByteLength, imageBytes.length);
		if (!hasExpectedSignature(contentType, imageBytes)) {
			throw new IllegalArgumentException("Image data signature does not match its content type");
		}
	}

	/** Validates the image byte length declared in metadata against the actual frame payload. */
	public static void validateImageLength(int declaredByteLength, int actualByteLength) {
		if (declaredByteLength < 1 || declaredByteLength > MAX_IMAGE_BYTES
				|| actualByteLength != declaredByteLength) {
			throw new IllegalArgumentException("Image upload data length does not match metadata");
		}
	}

	/** Computes the encoded frame size after validating header and image bounds. */
	public static int frameLength(int headerByteLength, int imageByteLength) {
		validateHeaderLength(headerByteLength, headerByteLength);
		if (imageByteLength < 1 || imageByteLength > MAX_IMAGE_BYTES) {
			throw new IllegalArgumentException("Image upload size is outside the allowed range");
		}
		return FRAME_PREFIX_LENGTH + headerByteLength + imageByteLength;
	}

	/** Returns whether a WebSocket image-upload message fits the configured maximum frame size. */
	public static boolean isWithinMaximumFrameSize(int frameByteLength) {
		return frameByteLength >= 0 && frameByteLength <= MAX_FRAME_BYTES;
	}

	/** Validates an incoming binary image-upload frame's total size. */
	public static void validateIncomingFrameLength(int frameByteLength) {
		if (frameByteLength < FRAME_PREFIX_LENGTH || frameByteLength > MAX_FRAME_BYTES) {
			throw new IllegalArgumentException("Image upload frame length is invalid");
		}
	}

	/** Validates the metadata-header length against configured bounds and remaining frame bytes. */
	public static void validateHeaderLength(int headerByteLength, int remainingFrameBytes) {
		if (headerByteLength < 1 || headerByteLength > MAX_HEADER_BYTES
				|| headerByteLength > remainingFrameBytes) {
			throw new IllegalArgumentException("Image upload metadata length is invalid");
		}
	}

	private static boolean hasExpectedSignature(String contentType, byte[] imageBytes) {
		if (contentType == null) {
			return false;
		}
		return switch (contentType) {
			case "image/png" -> imageBytes.length >= 8
					&& (imageBytes[0] & 0xFF) == 0x89
					&& imageBytes[1] == 'P' && imageBytes[2] == 'N' && imageBytes[3] == 'G'
					&& imageBytes[4] == 0x0D && imageBytes[5] == 0x0A
					&& imageBytes[6] == 0x1A && imageBytes[7] == 0x0A;
			case "image/jpeg" -> imageBytes.length >= 3
					&& (imageBytes[0] & 0xFF) == 0xFF
					&& (imageBytes[1] & 0xFF) == 0xD8
					&& (imageBytes[2] & 0xFF) == 0xFF;
			case "image/gif" -> imageBytes.length >= 6
					&& imageBytes[0] == 'G' && imageBytes[1] == 'I' && imageBytes[2] == 'F'
					&& imageBytes[3] == '8' && (imageBytes[4] == '7' || imageBytes[4] == '9')
					&& imageBytes[5] == 'a';
			case "image/webp" -> imageBytes.length >= 12
					&& imageBytes[0] == 'R' && imageBytes[1] == 'I' && imageBytes[2] == 'F' && imageBytes[3] == 'F'
					&& imageBytes[8] == 'W' && imageBytes[9] == 'E' && imageBytes[10] == 'B' && imageBytes[11] == 'P';
			default -> false;
		};
	}
}