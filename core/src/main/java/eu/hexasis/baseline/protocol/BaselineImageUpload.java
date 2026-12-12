package eu.hexasis.baseline.protocol;

import java.util.Arrays;
import java.util.Objects;

public record BaselineImageUpload(BaselineImageUploadMetadata metadata, byte[] imageBytes) {
	public BaselineImageUpload {
		Objects.requireNonNull(metadata, "metadata");
		Objects.requireNonNull(imageBytes, "imageBytes");
		imageBytes = Arrays.copyOf(imageBytes, imageBytes.length);
		BaselineImageUploadValidator.validateImageBytes(metadata.contentType(), metadata.byteLength(), imageBytes);
	}

	@Override
	public byte[] imageBytes() {
		return Arrays.copyOf(imageBytes, imageBytes.length);
	}
}