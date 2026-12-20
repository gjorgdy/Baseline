package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.events.GatewayPingEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

final class GatewayHeartbeatListener extends ListenerAdapter {
	private volatile Long lastHeartbeatAtMillis;

	@Override
	public void onGatewayPing(GatewayPingEvent event) {
		lastHeartbeatAtMillis = System.currentTimeMillis();
	}

	Long lastHeartbeatAtMillis() {
		return lastHeartbeatAtMillis;
	}
}