package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class MinecraftServerClient {
	private MinecraftServerClient() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length < 2 || args.length > 4) {
			System.err.println("Usage: MinecraftServerClient <server-id> <server-name> [host] [port]");
			System.exit(2);
		}

		String id = args[0];
		String name = args[1];
		UUID playerUuid = UUID.nameUUIDFromBytes((id + ":" + name).getBytes(StandardCharsets.UTF_8));
		String host = args.length >= 3 ? args[2] : "127.0.0.1";
		int port = args.length == 4 ? Integer.parseInt(args[3]) : 25579;
		new MinecraftServerClient().connect(id, name, playerUuid, host, port);
	}

	private void connect(String id, String name, UUID playerUuid, String host, int port) throws IOException {
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress(host, port), 5_000);
			BufferedReader serverInput = new BufferedReader(
					new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
			BufferedWriter serverOutput = new BufferedWriter(
					new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

			send(serverOutput, "HELLO\t" + BaselineProtocol.encode(id) + "\t" + BaselineProtocol.encode(name));
			String response = serverInput.readLine();
			if (!"WELCOME".equals(response)) {
				throw new IOException(response == null ? "Baseline server closed the connection" : response);
			}

			System.out.printf("Connected to Baseline as %s (%s). Type a message or /quit.%n", name, id);
			Thread listener = new Thread(() -> listen(serverInput), "baseline-client-listener");
			listener.setDaemon(true);
			listener.start();

			try (BufferedReader console = new BufferedReader(new InputStreamReader(System.in))) {
				String message;
				while ((message = console.readLine()) != null && !message.equals("/quit")) {
					if (!message.isBlank()) {
						boolean global = message.startsWith("!");
						String text = global ? message.substring(1).stripLeading() : message;
						if (!text.isBlank()) {
							String channel = global ? BaselineProtocol.GLOBAL_CHANNEL
									: BaselineProtocol.channelForServer(id);
							send(serverOutput, "MESSAGE\t" + BaselineProtocol.encode(channel)
									+ "\t" + BaselineProtocol.encode(playerUuid.toString())
									+ "\t" + BaselineProtocol.encode(name)
									+ "\t" + BaselineProtocol.encode(text));
						}
					}
				}
			}
			send(serverOutput, "QUIT");
		}
	}

	private void listen(BufferedReader serverInput) {
		try {
			String line;
			while ((line = serverInput.readLine()) != null) {
				String[] fields = line.split("\t", -1);
				if (fields.length == 7 && fields[0].equals("CHAT")) {
					String channel = BaselineProtocol.decode(fields[3]);
					String player = BaselineProtocol.decode(fields[5]);
					String message = BaselineProtocol.decode(fields[6]);
					if (BaselineProtocol.isGlobalChannel(channel)) {
						System.out.printf("[%s] G/<%s> (%s)%n", channel, player, message);
					} else {
						System.out.printf("[%s] %s: %s%n", channel, player, message);
					}
				} else if (fields.length == 2 && fields[0].equals("ERROR")) {
					System.err.println("Baseline server: " + BaselineProtocol.decode(fields[1]));
				}
			}
			System.out.println("Disconnected from Baseline.");
		} catch (IOException | IllegalArgumentException e) {
			System.err.println("Baseline connection failed: " + e.getMessage());
		}
	}

	private static void send(BufferedWriter writer, String line) throws IOException {
		writer.write(line);
		writer.newLine();
		writer.flush();
	}
}
