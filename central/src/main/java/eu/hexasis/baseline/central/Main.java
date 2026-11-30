package eu.hexasis.baseline.central;

import java.nio.file.Files;
import java.nio.file.Path;

public final class Main {
	private Main() {
	}

	public static void main(String[] args) throws Exception {
		String host = "127.0.0.1";
		int port = 25579;
		Path nicknamesFile = null;

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--host" -> host = requireValue(args, ++i, "--host");
				case "--port" -> port = Integer.parseInt(requireValue(args, ++i, "--port"));
				case "--nicknames" -> nicknamesFile = Path.of(requireValue(args, ++i, "--nicknames"));
				default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
			}
		}

		if (nicknamesFile == null) {
			nicknamesFile = defaultNicknamesFile();
		}
		new BaselineServer(host, port, NicknameStore.load(nicknamesFile)).run();
	}

	private static Path defaultNicknamesFile() {
		Path workingDirectory = Path.of("").toAbsolutePath().normalize();
		for (Path directory = workingDirectory; directory != null; directory = directory.getParent()) {
			if (Files.isRegularFile(directory.resolve("settings.gradle"))
					|| Files.isRegularFile(directory.resolve("settings.gradle.kts"))) {
				return directory.resolve("nicknames.json");
			}
		}
		return workingDirectory.resolve("nicknames.json");
	}

	private static String requireValue(String[] args, int index, String option) {
		if (index >= args.length) {
			throw new IllegalArgumentException("Missing value for " + option);
		}
		return args[index];
	}
}
