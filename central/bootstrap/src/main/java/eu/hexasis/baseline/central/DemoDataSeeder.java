package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.stores.AccountService;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class DemoDataSeeder {
	static final int SERVER_COUNT = 12;
	static final int PLAYERS_PER_SERVER = 24;
	static final int PLAYER_COUNT = SERVER_COUNT * PLAYERS_PER_SERVER;
	static final int AUDIT_ENTRY_COUNT = 40;
	static final int DISCORD_ROLE_COUNT = 4;
	static final int DISCORD_ACCOUNT_COUNT = 24;
	private static final List<IpGeolocation> LOCATIONS = List.of(
			new IpGeolocation("Portland", "Oregon", "United States", "US", 45.5152, -122.6784),
			new IpGeolocation("Mexico City", "Mexico City", "Mexico", "MX", 19.4326, -99.1332),
			new IpGeolocation("Sao Paulo", "Sao Paulo", "Brazil", "BR", -23.5505, -46.6333),
			new IpGeolocation("London", "England", "United Kingdom", "GB", 51.5072, -0.1276),
			new IpGeolocation("Paris", "Ile-de-France", "France", "FR", 48.8566, 2.3522),
			new IpGeolocation("Berlin", "Berlin", "Germany", "DE", 52.52, 13.405),
			new IpGeolocation("Istanbul", "Istanbul", "Turkey", "TR", 41.0082, 28.9784),
			new IpGeolocation("Nairobi", "Nairobi County", "Kenya", "KE", -1.2921, 36.8219),
			new IpGeolocation("Mumbai", "Maharashtra", "India", "IN", 19.076, 72.8777),
			new IpGeolocation("Tokyo", "Tokyo", "Japan", "JP", 35.6762, 139.6503),
			new IpGeolocation("Seoul", "Seoul", "South Korea", "KR", 37.5665, 126.978),
			new IpGeolocation("Sydney", "New South Wales", "Australia", "AU", -33.8688, 151.2093));
	static final int LOCATION_COUNT = LOCATIONS.size();
	private static final List<String> DEMO_ROLE_IDS = List.of(
			"demo-member", "demo-moderator", "demo-builder", "demo-vip");

	private DemoDataSeeder() {
	}

	static Map<String, String> seed(AccountService accounts) throws SQLException {
		Map<Integer, UUID> accountIds = new LinkedHashMap<>();
		for (int playerIndex = 0; playerIndex < PLAYER_COUNT; playerIndex++) {
			UUID playerId = playerId(playerIndex);
			UUID accountId = accounts.create(playerName(playerIndex));
			accounts.link(accountId, "minecraft", playerId.toString());
			accountIds.put(playerIndex, accountId);
		}

		Map<String, String> serverTokens = new LinkedHashMap<>();
		for (int serverIndex = 0; serverIndex < SERVER_COUNT; serverIndex++) {
			serverTokens.put(serverId(serverIndex), accounts.registerServer(
					serverId(serverIndex), serverName(serverIndex)));
		}

		seedPlayerLocations(accounts);
		seedDiscordData(accounts, accountIds);

		for (int auditIndex = 0; auditIndex < AUDIT_ENTRY_COUNT; auditIndex++) {
			accounts.recordAdminAction("demo.sample", "{\"entry\":" + auditIndex + "}",
					auditIndex % 7 == 0 ? "failure" : "success", "demo.operator", "127.0.0.1");
		}
		return Map.copyOf(serverTokens);
	}

	private static void seedPlayerLocations(AccountService accounts) throws SQLException {
		long observedAtMillis = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1);
		Map<String, IpGeolocation> geolocationsByIp = new LinkedHashMap<>();
		for (int serverIndex = 0; serverIndex < SERVER_COUNT; serverIndex++) {
			Map<UUID, String> playerIpAddresses = new LinkedHashMap<>();
			for (int playerOffset = 0; playerOffset < PLAYERS_PER_SERVER; playerOffset++) {
				int playerIndex = serverIndex * PLAYERS_PER_SERVER + playerOffset;
				int locationIndex = playerIndex % LOCATIONS.size();
				String ipAddress = demoIpAddress(locationIndex);
				playerIpAddresses.put(playerId(playerIndex), ipAddress);
				geolocationsByIp.put(ipAddress, LOCATIONS.get(locationIndex));
			}
			accounts.updatePlayerSessions("minecraft", serverId(serverIndex), playerIpAddresses, observedAtMillis);
		}
		for (Map.Entry<String, IpGeolocation> entry : geolocationsByIp.entrySet()) {
			accounts.saveIpGeolocation(entry.getKey(), entry.getValue(), System.currentTimeMillis());
		}
	}

	private static void seedDiscordData(AccountService accounts, Map<Integer, UUID> accountIds) throws SQLException {
		int channelIndex = 0;
		for (Channel channel : accounts.channels()) {
			channelIndex++;
			accounts.linkDiscordChannel(channel.serverId(), channel.channelId(), channel.displayName(),
					discordId("93", channelIndex), discordId("94", channelIndex),
					"demo-only-webhook-token-" + channelIndex);
		}

		for (int roleIndex = 0; roleIndex < DEMO_ROLE_IDS.size(); roleIndex++) {
			String roleId = DEMO_ROLE_IDS.get(roleIndex);
			accounts.registerRole(null, roleId, demoRoleName(roleIndex), demoRoleColor(roleIndex), roleIndex * 10);
			accounts.linkDiscordRole(null, roleId, discordId("95", roleIndex + 1));
		}

		for (int playerIndex = 0; playerIndex < DISCORD_ACCOUNT_COUNT; playerIndex++) {
			accounts.link(accountIds.get(playerIndex), "discord", discordId("96", playerIndex + 1));
		}
	}

	private static String demoRoleName(int roleIndex) {
		return switch (roleIndex) {
			case 0 -> "Demo Member";
			case 1 -> "Demo Moderator";
			case 2 -> "Demo Builder";
			case 3 -> "Demo VIP";
			default -> throw new IllegalArgumentException("Unknown demo role index: " + roleIndex);
		};
	}

	private static String demoRoleColor(int roleIndex) {
		return switch (roleIndex) {
			case 0 -> "#58A6FF";
			case 1 -> "#F0883E";
			case 2 -> "#3FB950";
			case 3 -> "#BC8CFF";
			default -> throw new IllegalArgumentException("Unknown demo role index: " + roleIndex);
		};
	}

	private static String discordId(String prefix, int index) {
		return prefix + "00000000000000" + String.format(java.util.Locale.ROOT, "%03d", index);
	}

	private static String demoIpAddress(int locationIndex) {
		return "192.0.2." + (locationIndex + 1);
	}

	static String serverId(int serverIndex) {
		return String.format(java.util.Locale.ROOT, "demo-server-%02d", serverIndex + 1);
	}

	static String serverName(int serverIndex) {
		return String.format(java.util.Locale.ROOT, "Demo Server %02d", serverIndex + 1);
	}

	static UUID playerId(int playerIndex) {
		return UUID.nameUUIDFromBytes(("baseline-webpanel-demo-player-" + playerIndex)
				.getBytes(StandardCharsets.UTF_8));
	}

	static String playerName(int playerIndex) {
		return String.format(java.util.Locale.ROOT, "Demo%04d", playerIndex + 1);
	}
}