package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

final class DemoGameServerClient extends WebSocketClient {
	private static final int MAX_PLAYERS = 40;
	private final String serverId;
	private final String serverName;
	private final String serverToken;
	private final int serverIndex;
	private final long startedAtMillis = System.currentTimeMillis();
	private final AtomicInteger statusSequence = new AtomicInteger();
	private volatile boolean welcomed;

	DemoGameServerClient(URI serverUri, String serverId, String serverName, String serverToken, int serverIndex) {
		super(serverUri);
		this.serverId = serverId;
		this.serverName = serverName;
		this.serverToken = serverToken;
		this.serverIndex = serverIndex;
	}

	@Override
	public void onOpen(ServerHandshake handshake) {
		send(BaselineProtocol.frame("HELLO", Map.of(
				"server_name", serverName,
				"platform", "minecraft",
				"server_token", serverToken)));
	}

	@Override
	public void onMessage(String message) {
		try {
			if (BaselineProtocol.parseFrame(message).type().equals("WELCOME")) {
				welcomed = true;
				publishNextStatus();
			}
		} catch (IllegalArgumentException ignored) {
		}
	}

	@Override
	public void onClose(int code, String reason, boolean remote) {
		welcomed = false;
	}

	@Override
	public void onError(Exception error) {
	}

	void publishNextStatus() {
		if (!welcomed || !isOpen()) {
			return;
		}
		int firstPlayerIndex = Math.floorMod(
				serverIndex * DemoDataSeeder.PLAYERS_PER_SERVER + statusSequence.getAndIncrement(),
				DemoDataSeeder.PLAYER_COUNT);
		List<BaselineServerStatus.Player> players = new ArrayList<>(DemoDataSeeder.PLAYERS_PER_SERVER);
		for (int playerOffset = 0; playerOffset < DemoDataSeeder.PLAYERS_PER_SERVER; playerOffset++) {
			int playerIndex = (firstPlayerIndex + playerOffset) % DemoDataSeeder.PLAYER_COUNT;
			players.add(new BaselineServerStatus.Player(
					DemoDataSeeder.playerId(playerIndex), DemoDataSeeder.playerName(playerIndex)));
		}
		long uptimeSeconds = (System.currentTimeMillis() - startedAtMillis) / 1_000;
		try {
			send(BaselineProtocol.encodeServerStatus(new BaselineServerStatus(
					serverId, serverName, uptimeSeconds, MAX_PLAYERS, players, "minecraft")));
		} catch (RuntimeException ignored) {
		}
	}
}