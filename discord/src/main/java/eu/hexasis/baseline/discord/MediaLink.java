package eu.hexasis.baseline.discord;

import java.net.URI;

record MediaLink(String fileName, String url) {
	private static final String DEFAULT_FILE_NAME = "attachment";

	MediaLink {
		String normalizedFileName = fileName == null ? "" : fileName.replace('\\', '/').strip();
		int separator = normalizedFileName.lastIndexOf('/');
		if (separator >= 0) {
			normalizedFileName = normalizedFileName.substring(separator + 1);
		}
		if (normalizedFileName.isBlank()) {
			normalizedFileName = fileNameFromUrl(url);
		}
		normalizedFileName = normalizedFileName.replaceAll("[\\[\\]\\p{Cntrl}]", "_").strip();
		fileName = normalizedFileName.isEmpty() ? DEFAULT_FILE_NAME : normalizedFileName;
	}

	static MediaLink fromUrl(String url) {
		return new MediaLink(fileNameFromUrl(url), url);
	}

	String toMarkdownLink() {
		return "[[" + fileName + "]](" + url + ")";
	}

	private static String fileNameFromUrl(String url) {
		if (url == null || url.isBlank()) {
			return DEFAULT_FILE_NAME;
		}
		try {
			String path = URI.create(url).getPath();
			if (path == null || path.isBlank()) {
				return DEFAULT_FILE_NAME;
			}
			int separator = path.lastIndexOf('/');
			String fileName = path.substring(separator + 1);
			return fileName.isBlank() ? DEFAULT_FILE_NAME : fileName;
		} catch (IllegalArgumentException exception) {
			return DEFAULT_FILE_NAME;
		}
	}
}