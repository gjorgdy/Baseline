package eu.hexasis.baseline.central;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineUserSubscription;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.DiscordEnvironmentSettings;
import eu.hexasis.baseline.discord.GameProfileResolver;
import eu.hexasis.baseline.discord.MinecraftProfileNameResolver;
import eu.hexasis.baseline.discord.MinecraftUsernameResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CentralAdminPanelServiceTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-CFG-005")
	void usesBaselineIdentityWhenCentralSettingsAreMissing() {
		CentralSettings settings = CentralSettings.fromStoredValuesOrDefaults(Map.of());

		assertEquals("Baseline", settings.serverName());
		assertEquals("baseline", settings.serverId());
		assertEquals(80, settings.webAdminPort());
		assertEquals(25579, settings.websocketPort());
		assertEquals("./assets/favicon.png", settings.webAdminLogo());
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-001")
	void savesSettingsWithoutReturningOrAuditingTheDiscordToken() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("central-settings.sqlite"))) {
			CentralAdminPanelService service = createService(accounts);
			JsonObject fields = new JsonObject();
			fields.addProperty("discordEnabled", "true");
			fields.addProperty("discordToken", "secret-discord-token");
			fields.addProperty("discordGuildId", "123456789012345678");
			fields.addProperty("discordAdminUserIds", "234567890123456789");
			fields.addProperty("websocketPath", "/");
			fields.addProperty("serverName", "River Central");
			fields.addProperty("serverId", "river-central");
			fields.addProperty("webAdminPort", "8080");
			fields.addProperty("websocketPort", "25581");
			fields.addProperty("webAdminLogo", "https://cdn.example.test/baseline.svg");

			assertTrue(service.perform("central.settings.save", fields).contains("restarting"));
			JsonObject savedSettings = service.settings();
			assertEquals("/", savedSettings.get("websocketPath").getAsString());
			assertEquals("River Central", savedSettings.get("serverName").getAsString());
			assertEquals("river-central", savedSettings.get("serverId").getAsString());
			assertEquals(8080, savedSettings.get("webAdminPort").getAsInt());
			assertEquals(25581, savedSettings.get("websocketPort").getAsInt());
			assertEquals("https://cdn.example.test/baseline.svg", savedSettings.get("webAdminLogo").getAsString());
			assertTrue(savedSettings.get("discordTokenConfigured").getAsBoolean());
			assertFalse(savedSettings.toString().contains("secret-discord-token"));
			assertFalse(accounts.recentAdminActions().getFirst().target().contains("secret-discord-token"));
			assertEquals("secret-discord-token", CentralSettings
					.fromStoredValuesOrDefaults(accounts.applicationSettings()).discordConfiguration().token());
			assertEquals("River Central", CentralSettings
					.fromStoredValuesOrDefaults(accounts.applicationSettings()).serverName());
			assertEquals("river-central", CentralSettings
					.fromStoredValuesOrDefaults(accounts.applicationSettings()).serverId());
			CentralSettings stored = CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings());
			assertEquals(8080, stored.webAdminPort());
			assertEquals(25581, stored.websocketPort());
			assertEquals("https://cdn.example.test/baseline.svg", stored.webAdminLogo());

			fields.remove("discordToken");
			fields.addProperty("websocketPath", "/relay/v2");
			service.perform("central.settings.save", fields);
			CentralSettings updated = CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings());
			assertEquals("/relay/v2", updated.websocketPath());
			assertEquals("secret-discord-token", updated.discordConfiguration().token());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-006")
	void savesCentralAndDiscordSettingsIndependentlyAndAppliesTokenMaskRules() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("independent-central-settings.sqlite"))) {
			Configuration discord = new Configuration(false, "stored-token", "123456789012345678",
					Set.of("234567890123456789"), "345678901234567890", "456789012345678901");
			accounts.saveApplicationSettings(new CentralSettings(
					discord, "/baseline", "Original Central", "original-central").toStoredValues());
			CentralAdminPanelService service = createService(accounts);

			JsonObject centralFields = new JsonObject();
			centralFields.addProperty("serverName", "Updated Central");
			service.perform("central.settings.save", centralFields);
			CentralSettings centralSaved = CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings());
			assertEquals("Updated Central", centralSaved.serverName());
			assertEquals("stored-token", centralSaved.discordConfiguration().token());

			JsonObject discordFields = new JsonObject();
			discordFields.addProperty("discordToken", "********************");
			service.perform("discord.settings.save", discordFields);
			CentralSettings maskedTokenSaved = CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings());
			assertEquals("stored-token", maskedTokenSaved.discordConfiguration().token());
			assertEquals("Updated Central", maskedTokenSaved.serverName());

			discordFields.addProperty("discordToken", "replacement-token");
			service.perform("discord.settings.save", discordFields);
			assertEquals("replacement-token", CentralSettings
					.fromStoredValuesOrDefaults(accounts.applicationSettings()).discordConfiguration().token());

			discordFields.addProperty("discordToken", "");
			service.perform("discord.settings.save", discordFields);
			assertNull(CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings())
					.discordConfiguration().token());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-002")
	void rejectsInvalidEnabledDiscordSettingsBeforePersisting() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("invalid-central-settings.sqlite"))) {
			CentralAdminPanelService service = createService(accounts);
			JsonObject fields = new JsonObject();
			fields.addProperty("discordEnabled", "true");
			fields.addProperty("discordToken", "test-token");
			fields.addProperty("discordGuildId", "not-a-snowflake");
			fields.addProperty("discordAdminUserIds", "234567890123456789");
			fields.addProperty("websocketPath", "/baseline");

			assertThrows(IllegalArgumentException.class, () -> service.perform("central.settings.save", fields));
			assertTrue(accounts.applicationSettings().isEmpty());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-003")
	void environmentManagedDiscordSettingsOverrideAndCannotBeChangedFromThePanel() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-env-settings.sqlite"))) {
			Configuration storedDiscord = new Configuration(false, null, "234567890123456789", Set.of(), null, null);
			accounts.saveApplicationSettings(new CentralSettings(storedDiscord, "/").toStoredValues());
			DiscordEnvironmentSettings environment = DiscordEnvironmentSettings.fromEnvironment(
					Map.of("DISCORD_GUILD_ID", "123456789012345678"));
			CentralAdminPanelService service = createService(accounts, environment);

			JsonObject settings = service.settings();
			assertEquals("123456789012345678", settings.get("discordGuildId").getAsString());
			assertTrue(settings.getAsJsonObject("discordEnvironmentManaged")
					.get("discordGuildId").getAsBoolean());

			JsonObject fields = new JsonObject();
			fields.addProperty("discordEnabled", "false");
			fields.addProperty("discordGuildId", "345678901234567890");
			fields.addProperty("discordAdminUserIds", "");
			fields.addProperty("websocketPath", "/");
			service.perform("central.settings.save", fields);

			CentralSettings persisted = CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings());
			assertEquals("234567890123456789", persisted.discordConfiguration().guildId());
			assertEquals("123456789012345678", service.settings().get("discordGuildId").getAsString());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CFG-004")
	void validatesDiscordSettingsAfterApplyingEnvironmentOverrides() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-env-startup.sqlite"))) {
			Configuration incompleteStoredSettings = new Configuration(true, null, null, Set.of(), null, null);
			accounts.saveApplicationSettings(new CentralSettings(incompleteStoredSettings, "/").toStoredValues());

			CentralSettings storedSettings = CentralSettings.loadOrInitialize(accounts);
			DiscordEnvironmentSettings environment = DiscordEnvironmentSettings.fromEnvironment(Map.of(
					"DISCORD_ENABLED", "true",
					"DISCORD_TOKEN", "environment-token",
					"DISCORD_GUILD_ID", "123456789012345678",
					"DISCORD_ADMIN_USER_IDS", "234567890123456789"));

			environment.applyTo(storedSettings.discordConfiguration()).validate();
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CEN-001")
	void appliesCentralEnvironmentVariablesIndependentlyToStoredSettings() {
		CentralSettings stored = new CentralSettings(
				new Configuration(false, null, null, Set.of(), null, null), "/stored", "Stored Name", "stored-id");
		CentralEnvironmentSettings environment = CentralEnvironmentSettings.fromEnvironment(Map.of(
				CentralEnvironmentSettings.SERVER_ID, "live-id",
				CentralEnvironmentSettings.WEBSOCKET_PATH, "/live",
				CentralEnvironmentSettings.WEB_ADMIN_PORT, "8081",
				CentralEnvironmentSettings.WEBSOCKET_PORT, "25582",
				CentralEnvironmentSettings.WEB_ADMIN_LOGO, "/assets/custom-logo.svg"));

		CentralSettings effective = environment.applyTo(stored);

		assertEquals("Stored Name", effective.serverName());
		assertEquals("live-id", effective.serverId());
		assertEquals("/live", effective.websocketPath());
		assertEquals(8081, effective.webAdminPort());
		assertEquals(25582, effective.websocketPort());
		assertEquals("/assets/custom-logo.svg", effective.webAdminLogo());
		assertFalse(environment.isConfigured(CentralEnvironmentSettings.SERVER_NAME));
		assertTrue(environment.isConfigured(CentralEnvironmentSettings.SERVER_ID));
		assertTrue(environment.isConfigured(CentralEnvironmentSettings.WEBSOCKET_PATH));
		assertTrue(environment.isConfigured(CentralEnvironmentSettings.WEB_ADMIN_PORT));
		assertTrue(environment.isConfigured(CentralEnvironmentSettings.WEBSOCKET_PORT));
		assertTrue(environment.isConfigured(CentralEnvironmentSettings.WEB_ADMIN_LOGO));
	}

	@Test
	@Tag("TestID=VCS-UT-CEN-002")
	void environmentManagedCentralSettingsOverrideAndCannotBeChangedFromThePanel() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("central-env-settings.sqlite"))) {
			accounts.saveApplicationSettings(new CentralSettings(
					new Configuration(false, null, null, Set.of(), null, null),
					"/stored", "Stored Name", "stored-id").toStoredValues());
			CentralEnvironmentSettings environment = CentralEnvironmentSettings.fromEnvironment(Map.of(
					CentralEnvironmentSettings.SERVER_NAME, "Production Central",
					CentralEnvironmentSettings.SERVER_ID, "production",
					CentralEnvironmentSettings.WEBSOCKET_PATH, "/production-relay",
					CentralEnvironmentSettings.WEB_ADMIN_PORT, "8082",
					CentralEnvironmentSettings.WEBSOCKET_PORT, "25583",
					CentralEnvironmentSettings.WEB_ADMIN_LOGO, "https://cdn.example.test/production.svg"));
			CentralAdminPanelService service = createService(accounts, environment, "Production Central", "production");

			JsonObject settings = service.settings();
			assertEquals("Production Central", settings.get("serverName").getAsString());
			assertEquals("production", settings.get("serverId").getAsString());
			assertEquals("/production-relay", settings.get("websocketPath").getAsString());
			assertEquals(8082, settings.get("webAdminPort").getAsInt());
			assertEquals(25583, settings.get("websocketPort").getAsInt());
			assertEquals("https://cdn.example.test/production.svg", settings.get("webAdminLogo").getAsString());
			assertTrue(settings.getAsJsonObject("centralEnvironmentManaged").get("serverName").getAsBoolean());
			assertTrue(settings.getAsJsonObject("centralEnvironmentManaged").get("serverId").getAsBoolean());
			assertTrue(settings.getAsJsonObject("centralEnvironmentManaged").get("websocketPath").getAsBoolean());
			assertTrue(settings.getAsJsonObject("centralEnvironmentManaged").get("webAdminPort").getAsBoolean());
			assertTrue(settings.getAsJsonObject("centralEnvironmentManaged").get("websocketPort").getAsBoolean());
			assertTrue(settings.getAsJsonObject("centralEnvironmentManaged").get("webAdminLogo").getAsBoolean());

			JsonObject fields = new JsonObject();
			fields.addProperty("serverName", "Panel Name");
			fields.addProperty("serverId", "panel-id");
			fields.addProperty("websocketPath", "/panel");
			fields.addProperty("discordEnabled", "false");
			service.perform("central.settings.save", fields);

			JsonObject afterSave = service.settings();
			assertEquals("Production Central", afterSave.get("serverName").getAsString());
			assertEquals("production", afterSave.get("serverId").getAsString());
			assertEquals("/production-relay", afterSave.get("websocketPath").getAsString());
			assertEquals(8082, afterSave.get("webAdminPort").getAsInt());
			assertEquals(25583, afterSave.get("websocketPort").getAsInt());
			assertEquals("https://cdn.example.test/production.svg", afterSave.get("webAdminLogo").getAsString());
			assertEquals("Production Central", service.serverName());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CEN-004")
	void restartsCentralOnlyAfterSettingsResponseHasBeenSent() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("central-settings-restart.sqlite"))) {
			AtomicInteger restartCount = new AtomicInteger();
			CentralAdminPanelService service = createService(accounts, CentralEnvironmentSettings.empty(),
					"Baseline", "baseline", restartCount::incrementAndGet);
			JsonObject fields = new JsonObject();
			fields.addProperty("discordEnabled", "false");
			fields.addProperty("websocketPath", "/baseline");

			service.perform("central.settings.save", fields);
			assertEquals(0, restartCount.get());
			service.afterActionResponse("account.create");
			assertEquals(0, restartCount.get());
			service.afterActionResponse("central.settings.save");
			assertEquals(1, restartCount.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CEN-003")
	void centralServerIdIsTheCanonicalAliasForGlobalRolesAndChannels() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("central-global-scope.sqlite"))) {
			accounts.ensureRole(null, "moderator", "Moderator", null);
			accounts.createChannel(null, "global-chat", "Global Chat");
			UUID accountId = accounts.create("Admin");
			accounts.grantRole(accountId, null, "moderator");
			CentralEnvironmentSettings environment = CentralEnvironmentSettings.fromEnvironment(
					Map.of(CentralEnvironmentSettings.SERVER_ID, "realm-central"));
			CentralAdminPanelService service = createService(accounts, environment, "Realm Central", "realm-central");

			JsonObject overview = service.overview();
			assertEquals("Realm Central", overview.get("centralServerName").getAsString());
			assertEquals("realm-central", overview.get("centralServerId").getAsString());
			assertTrue(overview.getAsJsonArray("roles").asList().stream()
					.anyMatch(role -> role.getAsString().equals("realm-central/moderator")));
			JsonObject account = overview.getAsJsonArray("accounts").get(0).getAsJsonObject();
			assertEquals("realm-central", account.getAsJsonArray("roles").get(0).getAsJsonObject()
					.get("scope").getAsString());
			JsonObject channel = overview.getAsJsonArray("channels").asList().stream()
					.map(element -> element.getAsJsonObject())
					.filter(item -> item.get("channelId").getAsString().equals("global-chat"))
					.findFirst().orElseThrow();
			assertEquals("realm-central", channel.get("serverId").getAsString());
			assertEquals("realm-central/global-chat", channel.get("reference").getAsString());
			assertEquals("realm-central/general", overview.get("globalChannel").getAsString());
			JsonObject duplicateServerFields = new JsonObject();
			duplicateServerFields.addProperty("serverId", "realm-central");
			duplicateServerFields.addProperty("displayName", "Duplicate ID");
			assertThrows(IllegalArgumentException.class,
					() -> service.perform("server.register", duplicateServerFields));

			JsonObject roleFields = new JsonObject();
			roleFields.addProperty("scope", "realm-central");
			roleFields.addProperty("roleId", "builder");
			roleFields.addProperty("displayName", "Builder");
			service.perform("role.define", roleFields);
			assertTrue(accounts.roleDefinitions().stream()
					.anyMatch(role -> role.serverId() == null && role.roleId().equals("builder")));

			JsonObject channelFields = new JsonObject();
			channelFields.addProperty("serverId", "realm-central");
			channelFields.addProperty("channelId", "announcements");
			channelFields.addProperty("displayName", "Announcements");
			service.perform("channel.create", channelFields);
			assertTrue(accounts.channels().stream()
					.anyMatch(storedChannel -> storedChannel.serverId() == null
							&& storedChannel.channelId().equals("announcements")));

			AccountServiceDiscordAdapter discordAdapter = new AccountServiceDiscordAdapter(accounts, "realm-central");
			assertEquals("realm-central", discordAdapter.globalServerId());
			assertTrue(discordAdapter.baselineRoleReferences().stream()
					.anyMatch(role -> role.serverId().equals("realm-central") && role.roleId().equals("moderator")));
			discordAdapter.ensureRole("realm-central", "discord-role", "Discord Role", null);
			discordAdapter.linkDiscordRole("realm-central", "discord-role", "123456789012345678");
			assertTrue(accounts.discordRoleMappings().containsKey("*/discord-role"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-010")
	void includesHytaleLinkedAccountsInPlayerStatistics() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("hytale-player-statistics.sqlite"))) {
			String serverId = "hytale-world";
			UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000940");
			UUID accountId = accounts.create("Hytale Player");
			accounts.registerServer(serverId, "Hytale World");
			accounts.link(accountId, "hytale", playerId.toString());
			accounts.updatePlayerSessions("hytale", serverId, Map.of(playerId, "203.0.113.8"),
					System.currentTimeMillis() - 10_000);

			CentralAdminPanelService service = createService(accounts);
			JsonObject statistics = service.playerStatistics("7d", serverId, null);
			JsonObject userStatistics = service.playerStatistics("7d", serverId, accountId.toString());

			assertEquals(1, statistics.getAsJsonArray("userOptions").size());
			assertEquals("Hytale Player", statistics.getAsJsonArray("userOptions").get(0)
					.getAsJsonObject().get("label").getAsString());
			assertEquals(1, userStatistics.get("uniquePlayers").getAsLong());
			assertEquals(1, userStatistics.get("sessionCount").getAsLong());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-STA-003")
	void summarizesPrivacySafeActivityAndEngagementAcrossServers() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("player-statistics.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerServer("creative", "Creative");
			UUID firstPlayer = UUID.randomUUID();
			UUID secondPlayer = UUID.randomUUID();
			UUID firstUser = accounts.create("Alex");
			UUID secondUser = accounts.create(null);
			accounts.link(firstUser, "minecraft", firstPlayer.toString());
			accounts.link(secondUser, "minecraft", secondPlayer.toString());
			long start = System.currentTimeMillis() - 20_000;
			accounts.updatePlayerSessions("survival", Map.of(
					firstPlayer, "203.0.113.1", secondPlayer, "203.0.113.2"), start);
			accounts.updatePlayerSessions("survival", Map.of(firstPlayer, "203.0.113.1"), start + 10_000);
			accounts.updatePlayerSessions("creative", Map.of(firstPlayer, "203.0.113.1"), start + 15_000);
			accounts.saveIpGeolocation("203.0.113.1",
					new IpGeolocation("San Jose", "California", "United States", "US", 37.3361, -121.8905), start);
			accounts.saveIpGeolocation("203.0.113.2",
					new IpGeolocation("London", "England", "United Kingdom", "GB", 51.5072, -0.1276), start);
			assertEquals(2, accounts.playerSessionHistory(firstUser).size());
			assertTrue(accounts.playerSessionHistory(firstUser).stream()
					.allMatch(session -> session.userId().equals(firstUser)));
			assertEquals(1, accounts.playerSessionHistory(secondUser).size());
			accounts.recordChatRelayVolume("survival", "Minecraft", start + 19_000, 3, 1);
			accounts.recordChatRelayVolume("survival-image-share", "Minecraft", start + 19_000, 5, 2);
			accounts.recordChatRelayVolume("discord", "Discord", start + 19_000, 2, 0);

			CentralAdminPanelService service = createService(accounts);
			long now = System.currentTimeMillis();
			JsonObject allTimeStatistics = service.playerStatistics("all", null, null);
			assertEquals("all", allTimeStatistics.get("range").getAsString());
			assertTrue(allTimeStatistics.get("rangeStart").getAsLong() <= start);
			assertTrue(allTimeStatistics.get("rangeStart").getAsLong()
					>= now - AccountService.RETENTION_PERIOD_MILLIS - 1_000L);
			assertEquals(3, allTimeStatistics.get("sessionCount").getAsLong());
			JsonObject statistics = service.playerStatistics("7d", null, null);
			assertEquals(2, statistics.get("uniquePlayers").getAsLong());
			assertFalse(statistics.has("playerSessions"));
			assertEquals(2, statistics.get("firstTimePlayers").getAsLong());
			assertEquals(0, statistics.get("returningPlayers").getAsLong());
			assertEquals(3, statistics.get("sessionCount").getAsLong());
			assertEquals(2, statistics.get("dailyPeak").getAsLong());
			assertEquals(2, statistics.get("weeklyPeak").getAsLong());
			assertFalse(statistics.toString().contains(firstPlayer.toString()));
			assertFalse(statistics.toString().contains(secondPlayer.toString()));
			long dayMillis = 24 * 60 * 60 * 1000L;
			JsonArray activity = statistics.getAsJsonArray("activity");
			long firstRangeBucket = Math.floorDiv(statistics.get("rangeStart").getAsLong(), dayMillis) * dayMillis;
			long firstRecordedBucket = Math.floorDiv(start, dayMillis) * dayMillis;
			assertEquals(Math.max(firstRangeBucket, firstRecordedBucket - dayMillis),
					activity.get(0).getAsJsonObject().get("bucketStart").getAsLong());
			assertEquals(firstRecordedBucket,
					activity.get(activity.size() - 1).getAsJsonObject().get("bucketStart").getAsLong());
			assertEquals(0, activity.get(0).getAsJsonObject().get("activePlayers").getAsInt());
			assertEquals(0, activity.get(0).getAsJsonObject().get("joins").getAsInt());
			JsonObject survival = statistics.getAsJsonArray("serverEngagement").asList().stream()
					.map(element -> element.getAsJsonObject())
					.filter(server -> server.get("serverId").getAsString().equals("survival"))
					.findFirst().orElseThrow();
			assertEquals(2, survival.get("uniquePlayers").getAsLong());
			assertEquals(2, survival.get("sessions").getAsLong());
			assertEquals(2, statistics.getAsJsonArray("chatRelayVolume").size());
			JsonObject survivalVolume = statistics.getAsJsonArray("chatRelayVolume").asList().stream()
					.map(element -> element.getAsJsonObject())
					.filter(entry -> entry.get("serverId").getAsString().equals("survival"))
					.findFirst().orElseThrow();
			assertEquals(8, survivalVolume.get("messages").getAsLong());
			assertEquals(3, survivalVolume.get("fanoutFailures").getAsLong());

			JsonObject filtered = service.playerStatistics("7d", "survival", null);
			assertEquals(2, filtered.get("uniquePlayers").getAsLong());
			assertEquals(2, filtered.get("sessionCount").getAsLong());
			assertEquals(1, filtered.getAsJsonArray("chatRelayVolume").size());
			assertEquals("survival",
					filtered.getAsJsonArray("chatRelayVolume").get(0).getAsJsonObject()
							.get("serverId").getAsString());

			JsonObject userFiltered = service.playerStatistics("7d", null, firstUser.toString());
			assertEquals(1, userFiltered.get("uniquePlayers").getAsLong());
			assertEquals(2, userFiltered.get("sessionCount").getAsLong());
			assertEquals(1, userFiltered.get("firstTimePlayers").getAsLong());
			assertEquals(firstUser.toString(), userFiltered.get("userId").getAsString());
			assertTrue(userFiltered.getAsJsonArray("userOptions").toString().contains("Alex"));
			JsonArray playerSessions = userFiltered.getAsJsonArray("playerSessions");
			assertEquals(2, playerSessions.size());
			assertTrue(playerSessions.toString().contains("survival"));
			assertFalse(playerSessions.toString().contains("203.0.113.1"));
			JsonObject geography = service.sessionGeography("7d", "survival");
			assertEquals(2, geography.getAsJsonArray("locations").size());
			assertFalse(geography.toString().contains("203.0.113.1"));
			assertFalse(geography.toString().contains(firstPlayer.toString()));
			assertThrows(IllegalArgumentException.class,
					() -> service.playerStatistics("7d", null, "not-a-uuid"));
			assertEquals(0, service.playerStatistics("7d", null, UUID.randomUUID().toString())
					.get("uniquePlayers").getAsLong());
			assertEquals(firstUser, accounts.merge(firstUser, secondUser));
			assertEquals(3, accounts.playerSessionHistory(firstUser).size());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-STA-004")
	void appliesInclusiveUtcDatesToStatisticsAndGeography() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("custom-statistics-range.sqlite"))) {
			CentralAdminPanelService service = createService(accounts);
			LocalDate endDate = LocalDate.now(ZoneOffset.UTC).minusDays(1);
			LocalDate startDate = endDate.minusDays(6);
			String start = startDate.toString();
			String end = endDate.toString();
			long expectedStart = startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
			long expectedEnd = endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();

			JsonObject statistics = service.playerStatistics("custom", null, null, start, end);
			assertEquals(expectedStart, statistics.get("rangeStart").getAsLong());
			assertEquals(expectedEnd, statistics.get("rangeEnd").getAsLong());
			assertTrue(statistics.getAsJsonArray("activity").isEmpty());

			JsonObject geography = service.sessionGeography("custom", null, start, end);
			assertEquals(expectedStart, geography.get("rangeStart").getAsLong());
			assertEquals(expectedEnd, geography.get("rangeEnd").getAsLong());
			assertTrue(geography.getAsJsonArray("locations").isEmpty());
			assertThrows(IllegalArgumentException.class,
					() -> service.playerStatistics("custom", null, null, end, start));
			assertThrows(IllegalArgumentException.class,
					() -> service.sessionGeography("custom", null, start, endDate.plusDays(2).toString()));
			assertThrows(IllegalArgumentException.class,
					() -> service.playerStatistics("custom", null, null, endDate.minusDays(180).toString(), end));
			LocalDate expiredEndDate = LocalDate.now(ZoneOffset.UTC).minusDays(200);
			assertThrows(IllegalArgumentException.class,
					() -> service.playerStatistics("custom", null, null,
							expiredEndDate.minusDays(1).toString(), expiredEndDate.toString()));
			assertThrows(IllegalArgumentException.class,
					() -> service.sessionGeography("custom", null, start, null));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-STA-005")
	void summarizesLeaderboardMetricsAcrossRetainedSessions() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("player-leaderboard.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerServer("creative", "Creative");
			UUID alexPlayer = UUID.randomUUID();
			UUID samPlayer = UUID.randomUUID();
			UUID alexUser = accounts.create("Alex");
			UUID samUser = accounts.create("Sam");
			accounts.link(alexUser, "minecraft", alexPlayer.toString());
			accounts.link(samUser, "minecraft", samPlayer.toString());
			long now = System.currentTimeMillis();
			long firstAlexSession = now - 3 * 24 * 60 * 60 * 1000L;
			accounts.updatePlayerSessions("survival", Map.of(alexPlayer, "203.0.113.1"), firstAlexSession);
			accounts.updatePlayerSessions("survival", Map.of(), firstAlexSession + 30 * 60 * 1000L);
			accounts.updatePlayerSessions("survival", Map.of(alexPlayer, "203.0.113.1"), firstAlexSession + 24 * 60 * 60 * 1000L);
			accounts.updatePlayerSessions("survival", Map.of(), firstAlexSession + 24 * 60 * 60 * 1000L + 60 * 60 * 1000L);
			long firstSamSession = now - 24 * 60 * 60 * 1000L;
			accounts.updatePlayerSessions("creative", Map.of(samPlayer, "203.0.113.2"), firstSamSession);
			accounts.updatePlayerSessions("creative", Map.of(), firstSamSession + 20 * 60 * 1000L);

			CentralAdminPanelService service = createService(accounts);
			JsonObject statistics = service.playerStatistics("7d", null, null);
			JsonArray leaderboard = statistics.getAsJsonArray("leaderboard");
			assertEquals(2, leaderboard.size());
			JsonObject alex = leaderboard.get(0).getAsJsonObject();
			assertEquals("Alex", alex.get("nickname").getAsString());
			assertEquals(90 * 60 * 1000L, alex.get("totalPlaytimeMillis").getAsLong());
			assertEquals(2, alex.get("sessionCount").getAsLong());
			assertTrue(alex.get("dailyAverageMillis").getAsLong() >= 29 * 60 * 1000L);
			assertTrue(alex.get("dailyAverageMillis").getAsLong() <= 31 * 60 * 1000L);
			assertTrue(alex.get("dedicationPercent").getAsDouble() > 2.0);
			assertTrue(alex.get("dedicationPercent").getAsDouble() < 2.2);
			JsonObject sam = leaderboard.get(1).getAsJsonObject();
			assertEquals("Sam", sam.get("nickname").getAsString());
			assertEquals(20 * 60 * 1000L, sam.get("totalPlaytimeMillis").getAsLong());
			assertEquals(1, sam.get("sessionCount").getAsLong());

			JsonArray serverFilteredLeaderboard = service.playerStatistics("7d", "survival", null)
					.getAsJsonArray("leaderboard");
			assertEquals(1, serverFilteredLeaderboard.size());
			assertEquals("Alex", serverFilteredLeaderboard.get(0).getAsJsonObject().get("nickname").getAsString());
			JsonArray playerFilteredLeaderboard = service.playerStatistics("7d", null, samUser.toString())
					.getAsJsonArray("leaderboard");
			assertEquals(1, playerFilteredLeaderboard.size());
			assertEquals("Sam", playerFilteredLeaderboard.get(0).getAsJsonObject().get("nickname").getAsString());

			String firstSessionDate = Instant.ofEpochMilli(firstAlexSession).atZone(ZoneOffset.UTC).toLocalDate().toString();
			JsonArray dateFilteredLeaderboard = service.playerStatistics(
					"custom", null, null, firstSessionDate, firstSessionDate).getAsJsonArray("leaderboard");
			assertEquals(1, dateFilteredLeaderboard.size());
			JsonObject dateFilteredAlex = dateFilteredLeaderboard.get(0).getAsJsonObject();
			assertEquals("Alex", dateFilteredAlex.get("nickname").getAsString());
			assertEquals(1, dateFilteredAlex.get("sessionCount").getAsLong());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-AUD-002")
	void auditsSuccessfulAndFailedActionsWithoutPersistingSensitiveFields() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-audit-service.sqlite"))) {
			CentralAdminPanelService service = createService(accounts);
			service.perform("account.list", new JsonObject(), "127.0.0.1", "pocket-id-admin-subject");

			JsonObject failedFields = new JsonObject();
			failedFields.addProperty("serverId", "survival");
			failedFields.addProperty("message", "private chat contents");
			failedFields.addProperty("webhookToken", "secret-webhook-token");
			assertThrows(IllegalArgumentException.class,
					() -> service.perform("unknown.operation", failedFields,
							"127.0.0.1", "pocket-id-admin-subject"));

			JsonArray auditEntries = service.auditLog();
			assertEquals(2, auditEntries.size());
			JsonObject failure = auditEntries.get(0).getAsJsonObject();
			assertEquals("unknown.operation", failure.get("action").getAsString());
			assertEquals("failure", failure.get("outcome").getAsString());
			assertEquals("pocket-id-admin-subject", failure.get("operatorIdentity").getAsString());
			assertEquals("127.0.0.1", failure.get("sourceAddress").getAsString());
			assertTrue(failure.get("target").getAsString().contains("survival"));
			JsonObject success = auditEntries.get(1).getAsJsonObject();
			assertEquals("success", success.get("outcome").getAsString());
			assertEquals("pocket-id-admin-subject", success.get("operatorIdentity").getAsString());
			assertFalse(auditEntries.toString().contains("private chat contents"));
			assertFalse(auditEntries.toString().contains("secret-webhook-token"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-004")
	void structuredActionsReuseAccountCommandsAndPreserveMultiWordValues() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-commands.sqlite"))) {
			CentralAdminPanelService service = createService(accounts);
			JsonObject fields = new JsonObject();
			fields.addProperty("nickname", "Account Name");

			String created = service.perform("account.create", fields);
			assertTrue(created.startsWith("Created account "));

			String listed = service.perform("account.list", new JsonObject());
			assertTrue(listed.contains("nickname=Account Name"));
			assertTrue(service.perform("discord.stats", new JsonObject()).contains("Linked accounts: 0"));
			assertThrows(IllegalArgumentException.class,
					() -> service.perform("account delete", new JsonObject()));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-011")
	void accountLinkActionsLinkDiscordIdsAndMinecraftUsernamesToSelectedAccounts() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-account-links.sqlite"))) {
			UUID accountId = accounts.create("Player");
			UUID minecraftId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
			MinecraftUsernameResolver resolver = username -> CompletableFuture.completedFuture(
					username.equals("PlayerName") ? Optional.of(minecraftId) : Optional.empty());
			CentralAdminPanelService service = createService(accounts, resolver);

			JsonObject discordFields = new JsonObject();
			discordFields.addProperty("accountId", accountId.toString());
			discordFields.addProperty("platform", "discord");
			discordFields.addProperty("externalId", "123456789012345678");
			service.perform("account.link", discordFields);

			JsonObject minecraftFields = new JsonObject();
			minecraftFields.addProperty("accountId", accountId.toString());
			minecraftFields.addProperty("minecraftUsername", "PlayerName");
			service.perform("account.linkUsername", minecraftFields);

			assertEquals(Set.of("discord:123456789012345678", "minecraft:" + minecraftId),
					accounts.find(accountId).links().stream()
							.map(link -> link.platform() + ":" + link.externalId()).collect(Collectors.toSet()));
			String replacementMinecraftId = "123e4567-e89b-12d3-a456-426614174001";
			JsonObject replacementFields = new JsonObject();
			replacementFields.addProperty("accountId", accountId.toString());
			replacementFields.addProperty("platform", "minecraft");
			replacementFields.addProperty("externalId", replacementMinecraftId);
			assertThrows(IllegalArgumentException.class,
					() -> service.perform("account.link", replacementFields));
			assertEquals(accountId, accounts.find("minecraft", minecraftId.toString()).id());

			replacementFields.addProperty("confirmReplacement", true);
			service.perform("account.link", replacementFields);
			assertNull(accounts.find("minecraft", minecraftId.toString()));
			assertEquals(accountId, accounts.find("minecraft", replacementMinecraftId).id());

			JsonObject missingUsernameFields = new JsonObject();
			missingUsernameFields.addProperty("accountId", accountId.toString());
			missingUsernameFields.addProperty("minecraftUsername", "UnknownName");
			assertThrows(IllegalArgumentException.class,
					() -> service.perform("account.linkUsername", missingUsernameFields));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-DI-003")
	void adminOverviewUsesTheInjectedResolverForHytaleProfileNames() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-hytale-names.sqlite"))) {
			UUID accountId = accounts.create("Hytale player");
			UUID hytaleId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
			accounts.link(accountId, "hytale", hytaleId.toString());
			GameProfileResolver resolver = new GameProfileResolver() {
				@Override
				public CompletableFuture<Optional<UUID>> resolve(String platform, String username) {
					return CompletableFuture.completedFuture(Optional.empty());
				}

				@Override
				public CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId) {
					return CompletableFuture.completedFuture(
							platform.equals("hytale") && playerId.equals(hytaleId)
									? Optional.of("HytalePlayer") : Optional.empty());
				}
			};
			CentralAdminPanelService service = createService(accounts, DiscordEnvironmentSettings.empty(), resolver,
					userId -> CompletableFuture.completedFuture(Optional.empty()));

			service.overview();
			JsonObject account = service.overview().getAsJsonArray("accounts").get(0).getAsJsonObject();

			assertEquals("HytalePlayer", linkFor(account, "hytale").get("username").getAsString());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-007")
	void resourceUpdateActionsPersistEditableServerAndRoleFields() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-resource-updates.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "helper", "Helper", "#112233", 1);
			var accountId = accounts.create("Player");
			accounts.grantRole(accountId, "survival", "helper");
			CentralAdminPanelService service = createService(accounts);

			JsonObject serverFields = new JsonObject();
			serverFields.addProperty("serverId", "survival");
			serverFields.addProperty("displayName", "Survival Network");
			serverFields.addProperty("profilePictureUrl", "https://example.com/survival.png");
			service.perform("server.update", serverFields);

			JsonObject roleFields = new JsonObject();
			roleFields.addProperty("scope", "survival");
			roleFields.addProperty("roleId", "helper");
			roleFields.addProperty("displayName", "Support Team");
			roleFields.addProperty("color", "#ABCDEF");
			roleFields.addProperty("priority", "8");
			service.perform("role.update", roleFields);

			JsonObject overview = service.overview();
			assertEquals("Survival Network", overview.getAsJsonArray("servers").get(0)
					.getAsJsonObject().get("name").getAsString());
			assertEquals("https://example.com/survival.png", overview.getAsJsonArray("servers").get(0)
					.getAsJsonObject().get("profilePictureUrl").getAsString());
			JsonObject role = overview.getAsJsonArray("roleDetails").get(0).getAsJsonObject();
			assertEquals("Support Team", role.get("displayName").getAsString());
			assertEquals("#ABCDEF", role.get("color").getAsString());
			assertEquals(8, role.get("priority").getAsInt());
			assertEquals("Support Team", accounts.find(accountId).roles().getFirst().displayName());
			assertEquals(8, accounts.find(accountId).roles().getFirst().priority());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-008")
	void overviewIncludesParentRoleLinksAcrossMultipleLevels() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-role-hierarchy.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "root", "Root", null);
			accounts.registerRole("survival", "branch", "Branch", null);
			accounts.registerRole("survival", "leaf", "Leaf", null);
			accounts.registerRole("survival", "twig", "Twig", null);
			accounts.setRoleParent("survival", "branch", "survival", "root");
			accounts.setRoleParent("survival", "leaf", "survival", "branch");
			accounts.setRoleParent("survival", "twig", "survival", "leaf");
			CentralAdminPanelService service = createService(accounts);

			String parentRoles = service.overview().getAsJsonArray("roleParents").toString();

			assertTrue(parentRoles.contains("\"childRole\":\"survival/branch\",\"parentRole\":\"survival/root\""));
			assertTrue(parentRoles.contains("\"childRole\":\"survival/leaf\",\"parentRole\":\"survival/branch\""));
			assertTrue(parentRoles.contains("\"childRole\":\"survival/twig\",\"parentRole\":\"survival/leaf\""));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-009")
	void roleUpdateCanSetAndClearNullableParentRole() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-role-parent-update.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "root", "Root", null);
			accounts.registerRole("survival", "child", "Child", null);
			CentralAdminPanelService service = createService(accounts);
			JsonObject roleFields = new JsonObject();
			roleFields.addProperty("scope", "survival");
			roleFields.addProperty("roleId", "child");
			roleFields.addProperty("displayName", "Child role");
			roleFields.addProperty("color", "#ABCDEF");
			roleFields.addProperty("priority", "1");
			roleFields.addProperty("parentRole", "survival/root");

			service.perform("role.update", roleFields);

			String parentRoles = service.overview().getAsJsonArray("roleParents").toString();
			assertTrue(parentRoles.contains("\"childRole\":\"survival/child\",\"parentRole\":\"survival/root\""));

			roleFields.addProperty("parentRole", "");
			service.perform("role.update", roleFields);

			assertEquals("[]", service.overview().getAsJsonArray("roleParents").toString());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-010")
	void adminCanDeleteAccountsServersAndRoles() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-resource-deletion.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.setDiscordStatusChannel("survival", "111111111111111111");
			accounts.registerRole(null, "visitor", "Visitor", null);
			accounts.registerRole("survival", "root", "Root", null);
			accounts.registerRole("survival", "child", "Child", null);
			accounts.registerRole("survival", "helper", "Helper", null);
			accounts.setRoleParent("survival", "child", "survival", "root");
			accounts.linkDiscordRole("survival", "root", "222222222222222222");
			accounts.linkDiscordRole("survival", "helper", "333333333333333333");
			var accountToDelete = accounts.create("Deleted account");
			var remainingAccount = accounts.create("Remaining account");
			accounts.link(accountToDelete, "discord", "444444444444444444");
			accounts.grantRole(accountToDelete, "survival", "helper");
			accounts.grantRole(remainingAccount, "survival", "child");
			accounts.grantRole(remainingAccount, null, "visitor");
			CentralAdminPanelService service = createService(accounts);

			JsonObject invalidAccountFields = new JsonObject();
			invalidAccountFields.addProperty("accountId", "not-a-uuid");
			assertThrows(IllegalArgumentException.class,
					() -> service.perform("account.delete", invalidAccountFields));

			JsonObject accountFields = new JsonObject();
			accountFields.addProperty("accountId", accountToDelete.toString());
			service.perform("account.delete", accountFields);
			assertNull(accounts.find(accountToDelete));

			JsonObject globalRoleFields = new JsonObject();
			globalRoleFields.addProperty("scope", "*");
			globalRoleFields.addProperty("roleId", "visitor");
			service.perform("role.delete", globalRoleFields);
			assertTrue(accounts.find(remainingAccount).roles().stream()
					.noneMatch(role -> role.roleId().equals("visitor")));

			JsonObject roleFields = new JsonObject();
			roleFields.addProperty("scope", "survival");
			roleFields.addProperty("roleId", "root");
			service.perform("role.delete", roleFields);
			assertFalse(accounts.discordRoleMappings().containsKey("survival/root"));
			assertTrue(service.overview().getAsJsonArray("roleParents").isEmpty());
			assertTrue(accounts.find(remainingAccount).roles().stream()
					.noneMatch(role -> role.roleId().equals("root")));

			JsonObject serverFields = new JsonObject();
			serverFields.addProperty("serverId", "survival");
			assertEquals("Deleted server survival and its scoped data, player sessions, and relay-volume history",
					service.perform("server.delete", serverFields));
			assertFalse(accounts.serverDisplayNames().containsKey("survival"));
			assertFalse(accounts.discordStatusChannels().containsKey("survival"));
			assertFalse(accounts.discordRoleMappings().keySet().stream()
					.anyMatch(role -> role.startsWith("survival/")));
			assertTrue(accounts.roleDefinitions().stream().noneMatch(role -> "survival".equals(role.serverId())));
			assertTrue(accounts.find(remainingAccount).roles().isEmpty());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-006")
	void broadcastEventUsesChannelField() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-event.sqlite"))) {
			CentralAdminPanelService service = createService(accounts);
			JsonObject fields = new JsonObject();
			fields.addProperty("type", "death");
			fields.addProperty("channel", "baseline/general");
			fields.addProperty("details", "Alex was slain by Zombie");

			IllegalStateException exception = assertThrows(IllegalStateException.class,
					() -> service.perform("event.broadcast", fields));
			assertEquals("The central relay is not running", exception.getMessage());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-CHN-001")
	void channelActionsCreateUpdateAndDeleteServerScopedChannels() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-channels.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			CentralAdminPanelService service = createService(accounts);
			JsonObject createFields = new JsonObject();
			createFields.addProperty("serverId", "survival");
			createFields.addProperty("channelId", "staff_chat");

			service.perform("channel.create", createFields);
			JsonObject channel = service.overview().getAsJsonArray("channels").asList().stream()
					.map(element -> element.getAsJsonObject())
					.filter(element -> element.get("channelId").getAsString().equals("staff_chat"))
					.findFirst().orElseThrow();
			assertEquals("Survival Staff chat", channel.get("displayName").getAsString());

			JsonObject updateFields = new JsonObject();
			updateFields.addProperty("serverId", "survival");
			updateFields.addProperty("channelId", "staff_chat");
			updateFields.addProperty("displayName", "Staff Room");
			service.perform("channel.update", updateFields);
			assertTrue(service.overview().toString().contains("Staff Room"));

			service.perform("channel.delete", updateFields);
			assertFalse(service.overview().toString().contains("staff_chat"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-EVT-001")
	void connectedServerDestinationsAcceptIdsAndDisplayNames() {
		Map<String, String> connectedServers = Map.of("vanilla", "Vanilla Survival");

		assertEquals("vanilla", BaselineServer.resolveConnectedServerId("vanilla", connectedServers));
		assertEquals("vanilla", BaselineServer.resolveConnectedServerId("VANILLA", connectedServers));
		assertEquals("vanilla", BaselineServer.resolveConnectedServerId("Vanilla Survival", connectedServers));
		assertNull(BaselineServer.resolveConnectedServerId("offline", connectedServers));
	}

	@Test
	@Tag("TestID=VCS-UT-OPS-001")
	void adminDestinationsResolveNetworkAndConnectedServerChannels() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("baseline", "general");
		Map<String, String> connectedServers = Map.of("survival", "Survival");
		Set<String> channelsWithAudience = Set.of("survival/general");

		assertEquals("baseline/general", BaselineServer.resolveAdminChannel(
				"global", scopes, connectedServers, channelsWithAudience::contains));
		assertEquals("survival/general", BaselineServer.resolveAdminChannel(
				"survival", scopes, connectedServers, channelsWithAudience::contains));
		assertEquals("survival/general", BaselineServer.resolveAdminChannel(
				"Survival", scopes, connectedServers, channelsWithAudience::contains));
		assertEquals("survival/general", BaselineServer.resolveAdminChannel(
				"survival/general", scopes, connectedServers, channelsWithAudience::contains));
	}

	@Test
	@Tag("TestID=VCS-UT-OPS-002")
	void adminDestinationsRejectOfflineServersAndChannelsWithoutAudience() {
		ChatScopeConfiguration scopes = new ChatScopeConfiguration("baseline", "general");

		assertThrows(IllegalArgumentException.class,
				() -> BaselineServer.resolveAdminChannel("offline", scopes, Map.of(), channel -> false));
		assertThrows(IllegalArgumentException.class,
				() -> BaselineServer.resolveAdminChannel("offline/general", scopes, Map.of(), channel -> false));
	}

	@Test
	@Tag("TestID=VCS-UT-EVT-002")
	void connectedServerDisplayNamesMustBeUnambiguous() {
		Map<String, String> connectedServers = Map.of(
				"vanilla", "Minecraft", "modded", "Minecraft");

		IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
				() -> BaselineServer.resolveConnectedServerId("Minecraft", connectedServers));
		assertEquals("Server name is ambiguous; use its connected server ID", exception.getMessage());
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-005")
	void overviewIncludesMappingsWithoutExposingWebhookCredentials() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-overview.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.linkDiscordChannel("baseline/general", "123456", "987654", "webhook-secret");
			CentralAdminPanelService service = createService(accounts);

			JsonObject overview = service.overview();
			String response = overview.toString();
			assertTrue(response.contains("baseline/general"));
			assertTrue(response.contains("123456"));
			assertTrue(response.contains("survival"));
			assertFalse(response.contains("webhook-secret"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-013")
	void serverOverviewShowsWhitelistAndRemoveActionRevokesAccess() throws Exception {
		UUID minecraftId = UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-server-details.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "whitelist", "Whitelist", null);
			UUID accountId = accounts.create("Player");
			accounts.link(accountId, "minecraft", minecraftId.toString());
			accounts.grantRole(accountId, "survival", "whitelist");
			CentralAdminPanelService service = createService(accounts);

			JsonObject serverJson = service.overview().getAsJsonArray("servers").get(0).getAsJsonObject();
			assertFalse(serverJson.get("online").getAsBoolean());
			assertEquals("offline", serverJson.get("health").getAsString());
			assertTrue(serverJson.get("playerCount").isJsonNull());
			assertTrue(serverJson.get("maxPlayers").isJsonNull());
			assertTrue(serverJson.get("liveStatus").isJsonNull());
			JsonObject statistics = service.overview().getAsJsonObject("statistics");
			assertEquals(0, statistics.get("onlinePlayers").getAsInt());
			assertEquals(0, statistics.get("messagesLastHour").getAsInt());
			assertEquals(0, statistics.get("messagesLastDay").getAsInt());
			assertEquals(0, statistics.get("packetsLastHour").getAsInt());
			assertEquals(0, statistics.get("packetsLastDay").getAsInt());
			assertFalse(statistics.has("registeredServers"));
			assertFalse(statistics.has("connectedServers"));
			assertTrue(service.overview().getAsJsonArray("onlinePlayers").isEmpty());
			JsonObject whitelistedPlayer = serverJson.getAsJsonArray("whitelistedPlayers").get(0).getAsJsonObject();
			assertEquals(minecraftId.toString(), whitelistedPlayer.get("id").getAsString());
			assertEquals("Player", whitelistedPlayer.get("username").getAsString());

			JsonObject fields = new JsonObject();
			fields.addProperty("serverId", "survival");
			fields.addProperty("playerUuid", minecraftId.toString());
			assertTrue(service.perform("server.whitelist.remove", fields).contains("Removed"));
			assertTrue(accounts.whitelistedMinecraftPlayers("survival").isEmpty());
			assertThrows(IllegalArgumentException.class, () -> service.perform("server.whitelist.remove", fields));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-OVW-003")
	void overviewReportsLiveServerHealthAndCapacity() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("overview-capacity.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			long serverStartedAtMillis = System.currentTimeMillis() - 3_600_000;
			BaselineServerStatus status = new BaselineServerStatus(
					"survival", "Survival", 1, serverStartedAtMillis, 20,
					List.of(new BaselineServerStatus.Player(
							UUID.fromString("123e4567-e89b-12d3-a456-426614174001"), "Alex")), "minecraft");
			CentralServerOperations server = centralServerOperations(
					Map.of("survival", "Survival"), Map.of("survival", status));

			JsonObject serverJson = createService(accounts, server).overview()
					.getAsJsonArray("servers").get(0).getAsJsonObject();

			assertEquals("healthy", serverJson.get("health").getAsString());
			assertEquals(1, serverJson.get("playerCount").getAsInt());
			assertEquals(20, serverJson.get("maxPlayers").getAsInt());
			long elapsedUptimeSeconds = serverJson.get("uptimeSeconds").getAsLong();
			assertTrue(elapsedUptimeSeconds >= 3_600 && elapsedUptimeSeconds <= 3_601);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-OVW-004")
	void overviewIncludesTheLastServerHeartbeatTimestamp() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("overview-heartbeat.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			long heartbeatAtMillis = 1_700_000_000_000L;
			CentralServerOperations server = centralServerOperations(Map.of(), Map.of(),
					Map.of("survival", heartbeatAtMillis));

			JsonObject serverJson = createService(accounts, server).overview()
					.getAsJsonArray("servers").get(0).getAsJsonObject();

			assertEquals(heartbeatAtMillis, serverJson.get("lastHeartbeatAtMillis").getAsLong());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-OVW-005")
	void onlinePlayerOverviewIncludesBaselineAccountIdForLinkedIdentity() throws Exception {
		UUID playerId = UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("overview-online-player.sqlite"))) {
			UUID accountId = accounts.create("Alex");
			accounts.registerServer("survival", "Survival");
			accounts.link(accountId, "minecraft", playerId.toString());
			CentralServerOperations server = centralServerOperations(Map.of("survival", "Survival"), Map.of(),
					Map.of(), List.of(new BaselineOnlinePlayer("survival", playerId, "Alex")));

			JsonObject onlinePlayer = createService(accounts, server).overview()
					.getAsJsonArray("onlinePlayers").get(0).getAsJsonObject();

			assertEquals(accountId.toString(), onlinePlayer.get("userId").getAsString());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-011")
	void dashboardShowsHytalePlatformLiveAndWhitelistProfiles() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("hytale-admin-panel.sqlite"))) {
			String serverId = "hytale-world";
			UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000950");
			UUID accountId = accounts.create("Hytale Nickname");
			accounts.registerServer(serverId, "Hytale World");
			accounts.registerConnectedServer(serverId, "Hytale World", null, "hytale");
			accounts.registerRole(serverId, "whitelist", "Whitelist", null);
			accounts.link(accountId, "hytale", playerId.toString());
			accounts.grantRole(accountId, serverId, "whitelist");

			JsonObject overview = createService(accounts).overview();
			JsonObject serverJson = overview.getAsJsonArray("servers").asList().stream()
					.map(server -> server.getAsJsonObject())
					.filter(server -> server.get("id").getAsString().equals(serverId))
					.findFirst().orElseThrow();
			BaselineServerStatus status = new BaselineServerStatus(serverId, "Hytale World", 5, 20,
					List.of(new BaselineServerStatus.Player(playerId, "Hytale Guest")), "hytale");
			JsonObject liveStatus = CentralAdminPanelService.liveStatusJsonByPlatform(status,
					Map.of(new BaselineUserSubscription("hytale", playerId), accounts.find(accountId)))
					.getAsJsonObject();

			assertEquals("hytale", serverJson.get("platform").getAsString());
			assertEquals(playerId.toString(), serverJson.getAsJsonArray("whitelistedPlayers")
					.get(0).getAsJsonObject().get("id").getAsString());
			assertEquals(accountId.toString(), liveStatus.getAsJsonArray("online_users").get(0).getAsString());
			assertEquals("Hytale Nickname", liveStatus.getAsJsonArray("online_user_details")
					.get(0).getAsJsonObject().get("nickname").getAsString());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-014")
	void liveServerStatusExposesBaselineNicknamesWithoutMinecraftNamesOrAddresses() throws Exception {
		UUID minecraftId = UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-live-status.sqlite"))) {
			UUID baselineId = accounts.create("Private Nickname");
			accounts.link(baselineId, "minecraft", minecraftId.toString());
			Account account = accounts.find(baselineId);
			BaselineServerStatus liveStatus = new BaselineServerStatus("survival", "Survival", 10, 20, List.of(
					new BaselineServerStatus.Player(minecraftId, "MinecraftName", "198.51.100.42"),
					new BaselineServerStatus.Player(
							UUID.fromString("123e4567-e89b-12d3-a456-426614174002"), "UnlinkedPlayer")));

			JsonObject statusJson = CentralAdminPanelService.liveStatusJson(liveStatus, Map.of(minecraftId, account))
					.getAsJsonObject();

			assertEquals(Set.of("uptimeSeconds", "online_users", "online_user_details"), statusJson.keySet());
			assertEquals(1, statusJson.getAsJsonArray("online_users").size());
			assertEquals(baselineId.toString(), statusJson.getAsJsonArray("online_users").get(0).getAsString());
			assertEquals("Private Nickname", statusJson.getAsJsonArray("online_user_details").get(0)
					.getAsJsonObject().get("nickname").getAsString());
			assertFalse(statusJson.toString().contains("MinecraftName"));
			assertFalse(statusJson.toString().contains("198.51.100.42"));
			assertTrue(statusJson.toString().contains("Private Nickname"));
			assertFalse(statusJson.toString().contains("UnlinkedPlayer"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WEB-012")
	void overviewResolvesAndCachesLinkedExternalUsernames() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("admin-usernames.sqlite"))) {
			UUID accountId = accounts.create("Player");
			String discordId = "123456789012345678";
			UUID minecraftId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
			accounts.link(accountId, "discord", discordId);
			accounts.link(accountId, "minecraft", minecraftId.toString());
			AtomicInteger discordLookups = new AtomicInteger();
			AtomicInteger minecraftLookups = new AtomicInteger();
			CompletableFuture<Optional<String>> discordUsernameLookup = new CompletableFuture<>();
			CompletableFuture<Optional<String>> minecraftUsernameLookup = new CompletableFuture<>();
			CentralAdminPanelService service = createService(accounts,
					username -> CompletableFuture.completedFuture(Optional.empty()),
					profileId -> {
						assertEquals(minecraftId, profileId);
						minecraftLookups.incrementAndGet();
						return minecraftUsernameLookup;
					},
					userId -> {
						assertEquals(discordId, userId);
						discordLookups.incrementAndGet();
						return discordUsernameLookup;
					});

			JsonObject initialAccount = service.overview().getAsJsonArray("accounts").get(0).getAsJsonObject();
			assertTrue(linkFor(initialAccount, "discord").get("username").isJsonNull());
			assertFalse(discordUsernameLookup.isDone());
			assertFalse(minecraftUsernameLookup.isDone());
			discordUsernameLookup.complete(Optional.of("DiscordPlayer"));
			minecraftUsernameLookup.complete(Optional.of("MinecraftPlayer"));
			JsonObject resolvedAccount = service.overview().getAsJsonArray("accounts").get(0).getAsJsonObject();
			assertEquals("DiscordPlayer", linkFor(resolvedAccount, "discord").get("username").getAsString());
			assertEquals("MinecraftPlayer", linkFor(resolvedAccount, "minecraft").get("username").getAsString());
			service.overview();
			assertEquals(1, discordLookups.get());
			assertEquals(1, minecraftLookups.get());
		}
	}

	private static JsonObject linkFor(JsonObject account, String platform) {
		return account.getAsJsonArray("links").asList().stream()
				.map(link -> link.getAsJsonObject())
				.filter(link -> link.get("platform").getAsString().equals(platform))
				.findFirst().orElseThrow();
	}

	private CentralAdminPanelService createService(AccountService accounts) {
		return createService(accounts, DiscordEnvironmentSettings.empty(),
				username -> CompletableFuture.completedFuture(Optional.empty()),
				profileId -> CompletableFuture.completedFuture(Optional.empty()),
				userId -> CompletableFuture.completedFuture(Optional.empty()));
	}

	private CentralAdminPanelService createService(AccountService accounts,
			DiscordEnvironmentSettings discordEnvironmentSettings) {
		return createService(accounts, discordEnvironmentSettings,
				username -> CompletableFuture.completedFuture(Optional.empty()),
				profileId -> CompletableFuture.completedFuture(Optional.empty()),
				userId -> CompletableFuture.completedFuture(Optional.empty()));
	}

	private CentralAdminPanelService createService(AccountService accounts, MinecraftUsernameResolver resolver) {
		return createService(accounts, DiscordEnvironmentSettings.empty(), resolver,
				profileId -> CompletableFuture.completedFuture(Optional.empty()),
				userId -> CompletableFuture.completedFuture(Optional.empty()));
	}

	private CentralAdminPanelService createService(AccountService accounts, MinecraftUsernameResolver resolver,
			MinecraftProfileNameResolver profileNameResolver,
			Function<String, CompletableFuture<Optional<String>>> discordUsernameResolver) {
		return createService(accounts, DiscordEnvironmentSettings.empty(), resolver, profileNameResolver,
				discordUsernameResolver);
	}

	private CentralAdminPanelService createService(AccountService accounts,
			DiscordEnvironmentSettings discordEnvironmentSettings, MinecraftUsernameResolver usernameResolver,
			MinecraftProfileNameResolver profileNameResolver,
			Function<String, CompletableFuture<Optional<String>>> discordUsernameResolver) {
		GameProfileResolver profileResolver = new GameProfileResolver() {
			@Override
			public CompletableFuture<Optional<UUID>> resolve(String platform, String username) {
				return platform.equals("minecraft")
						? usernameResolver.resolve(username) : CompletableFuture.completedFuture(Optional.empty());
			}

			@Override
			public CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId) {
				return platform.equals("minecraft")
						? profileNameResolver.resolveUsername(playerId)
						: CompletableFuture.completedFuture(Optional.empty());
			}
		};
		return createService(accounts, discordEnvironmentSettings, profileResolver, discordUsernameResolver);
	}

	private CentralAdminPanelService createService(AccountService accounts,
			DiscordEnvironmentSettings discordEnvironmentSettings, GameProfileResolver profileResolver,
			Function<String, CompletableFuture<Optional<String>>> discordUsernameResolver) {
		CentralServerOperations server = centralServerOperations();
		ExternalUsernameCache discordUsernameCache = new ExternalUsernameCache(discordUsernameResolver);
		ExternalUsernameCache minecraftUsernameCache = new ExternalUsernameCache(
				profileId -> profileResolver.resolveUsername("minecraft", UUID.fromString(profileId)));
		ExternalUsernameCache hytaleUsernameCache = new ExternalUsernameCache(
				profileId -> profileResolver.resolveUsername("hytale", UUID.fromString(profileId)));
		return new CentralAdminPanelService(accounts, server,
				new PlayerStatisticsService(accounts, server), () -> null, discordEnvironmentSettings,
				profileResolver, discordUsernameCache, minecraftUsernameCache, hytaleUsernameCache);
	}

	private CentralAdminPanelService createService(AccountService accounts,
			CentralEnvironmentSettings centralEnvironmentSettings, String serverName, String serverId) {
		return createService(accounts, centralEnvironmentSettings, serverName, serverId, () -> { });
	}

	private CentralAdminPanelService createService(AccountService accounts,
			CentralEnvironmentSettings centralEnvironmentSettings, String serverName, String serverId,
			Runnable restartCentral) {
		CentralServerOperations server = centralServerOperations();
		GameProfileResolver profileResolver = new GameProfileResolver() {
			@Override
			public CompletableFuture<Optional<UUID>> resolve(String platform, String username) {
				return CompletableFuture.completedFuture(Optional.empty());
			}

			@Override
			public CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId) {
				return CompletableFuture.completedFuture(Optional.empty());
			}
		};
		Function<String, CompletableFuture<Optional<String>>> noUsername =
				ignored -> CompletableFuture.completedFuture(Optional.empty());
		return new CentralAdminPanelService(accounts, server, new PlayerStatisticsService(accounts, server),
				() -> null, DiscordEnvironmentSettings.empty(), centralEnvironmentSettings, serverName, serverId,
				"./assets/favicon.png", profileResolver, new ExternalUsernameCache(noUsername),
				new ExternalUsernameCache(noUsername), new ExternalUsernameCache(noUsername), restartCentral);
	}

	private static CentralServerOperations centralServerOperations() {
		return centralServerOperations(Map.of(), Map.of());
	}

	private CentralAdminPanelService createService(AccountService accounts, CentralServerOperations server) {
		GameProfileResolver profileResolver = new GameProfileResolver() {
			@Override
			public CompletableFuture<Optional<UUID>> resolve(String platform, String username) {
				return CompletableFuture.completedFuture(Optional.empty());
			}

			@Override
			public CompletableFuture<Optional<String>> resolveUsername(String platform, UUID playerId) {
				return CompletableFuture.completedFuture(Optional.empty());
			}
		};
		Function<String, CompletableFuture<Optional<String>>> noUsername =
				ignored -> CompletableFuture.completedFuture(Optional.empty());
		return new CentralAdminPanelService(accounts, server, new PlayerStatisticsService(accounts, server),
				() -> null, DiscordEnvironmentSettings.empty(), profileResolver,
				new ExternalUsernameCache(noUsername),
				new ExternalUsernameCache(id -> profileResolver.resolveUsername("minecraft", UUID.fromString(id))),
				new ExternalUsernameCache(id -> profileResolver.resolveUsername("hytale", UUID.fromString(id))));
	}

	private static CentralServerOperations centralServerOperations(
			Map<String, String> connectedServers, Map<String, BaselineServerStatus> serverStatuses) {
		return centralServerOperations(connectedServers, serverStatuses, Map.of());
	}

	private static CentralServerOperations centralServerOperations(
			Map<String, String> connectedServers, Map<String, BaselineServerStatus> serverStatuses,
			Map<String, Long> heartbeatAtMillis) {
		return centralServerOperations(connectedServers, serverStatuses, heartbeatAtMillis, List.of());
	}

	private static CentralServerOperations centralServerOperations(
			Map<String, String> connectedServers, Map<String, BaselineServerStatus> serverStatuses,
			Map<String, Long> heartbeatAtMillis, List<BaselineOnlinePlayer> onlinePlayers) {
		return new CentralServerOperations() {
			@Override
			public Map<String, String> connectedServerNames() {
				return connectedServers;
			}

			@Override
			public List<BaselineOnlinePlayer> onlinePlayers() {
				return onlinePlayers;
			}

			@Override
			public BaselineServerStatus connectedServerStatus(String serverId) {
				return serverStatuses.get(serverId);
			}

			@Override
			public Long lastHeartbeatAtMillis(String serverId) {
				return heartbeatAtMillis.get(serverId);
			}

			@Override
			public String adminGlobalChannel() {
				return "baseline/general";
			}

			@Override
			public boolean isReady() {
				return false;
			}

			@Override
			public String executeAdminSay(String channelName, String message) {
				throw new IllegalStateException("The central relay is not running");
			}

			@Override
			public String executeAdminEvent(String type, String channelOrServer, String details) {
				throw new IllegalStateException("The central relay is not running");
			}

			@Override
			public void addRelayTrafficListener(Consumer<JsonObject> listener) {
			}

			@Override
			public void removeRelayTrafficListener(Consumer<JsonObject> listener) {
			}
		};
	}
}