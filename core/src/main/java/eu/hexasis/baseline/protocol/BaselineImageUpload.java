package eu.hexasis.baseline.protocol;

import java.util.Arrays;
import java.util.Objects;

public record BaselineImageUpload(BaselineImageUploadMetadata metadata, byte[] imageBytes) {
	public BaselineImageUpload {
		Objects.requireNonNull(metadata, "metadata");
		Objects.requireNonNull(imageBytes, "imageBytes");
		imageBytes = Arrays.copyOf(imageBytes, imageBytes.length);
		if (imageBytes.length != metadata.byteLength()) {
			throw new IllegalArgumentException("Image data length does not match metadata");
		}
		BaselineProtocol.validateImageSignature(metadata.contentType(), imageBytes);
	}

	@Override
	public byte[] imageBytes() {
		return Arrays.copyOf(imageBytes, imageBytes.length);
	}
}