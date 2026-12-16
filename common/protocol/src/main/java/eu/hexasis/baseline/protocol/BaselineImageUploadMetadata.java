package eu.hexasis.baseline.protocol;

public record BaselineImageUploadMetadata(
		String channel,
		BaselineUser user,
		String fileName,
		String contentType,
		String caption,
		int byteLength) {
	public BaselineImageUploadMetadata {
		BaselineImageUploadValidator.validateUploadMetadata(channel, user, fileName, contentType, caption, byteLength);
	}
}