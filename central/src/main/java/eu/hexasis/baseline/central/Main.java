package eu.hexasis.baseline.central;

public final class Main {
	private Main() {
	}

	public static void main(String[] args) throws Exception {
		String host = "127.0.0.1";
		int port = 25579;

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--host" -> host = requireValue(args, ++i, "--host");
				case "--port" -> port = Integer.parseInt(requireValue(args, ++i, "--port"));
				default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
			}
		}

		new BaselineServer(host, port).run();
	}

	private static String requireValue(String[] args, int index, String option) {
		if (index >= args.length) {
			throw new IllegalArgumentException("Missing value for " + option);
		}
		return args[index];
	}
}
