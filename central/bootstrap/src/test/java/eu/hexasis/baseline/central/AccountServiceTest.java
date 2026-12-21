package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.UserRole;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginRequest;
import eu.hexasis.baseline.stats.BaselineStatistics;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class AccountServiceTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-SRV-001")
	void notifiesServerChangeListenerAfterServerRegistrationRenameMetadataUpdateAndRemoval() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("server-change-listener.sqlite"))) {
			AtomicInteger changes = new AtomicInteger();
			AtomicInteger secondChanges = new AtomicInteger();
			accounts.addServerChangeListener(changes::incrementAndGet);
			accounts.addServerChangeListener(secondChanges::incrementAndGet);

			accounts.registerServer("survival", "Survival");
			assertEquals(1, changes.get());
			assertEquals(1, secondChanges.get());
			accounts.updateServerDisplayName("survival", "Survival SMP");
			assertEquals(2, changes.get());
			assertEquals(2, secondChanges.get());
			accounts.registerConnectedServer("survival", "Survival Connected", null);
			assertEquals(3, changes.get());
			assertEquals(3, secondChanges.get());
			accounts.deleteServer("survival");
			assertEquals(4, changes.get());
			assertEquals(4, secondChanges.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-DSY-002")
	void notifiesDiscordUnlinkListenerAndPreservesBaselineRoles() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-unlink-listener.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "member", "Member", null);
			UUID accountId = accounts.create("Player");
			String discordId = "123456789012345678";
			accounts.link(accountId, "discord", discordId);
			accounts.grantRole(accountId, "survival", "member");
			AtomicReference<String> unlinkedDiscordId = new AtomicReference<>();
			AtomicReference<String> secondUnlinkedDiscordId = new AtomicReference<>();
			accounts.addDiscordAccountUnlinkListener(unlinkedDiscordId::set);
			accounts.addDiscordAccountUnlinkListener(secondUnlinkedDiscordId::set);

			accounts.unlink(accountId, "discord", discordId);

			assertEquals(discordId, unlinkedDiscordId.get());
			assertEquals(discordId, secondUnlinkedDiscordId.get());
			assertNull(accounts.find("discord", discordId));
			assertTrue(accounts.find(accountId).hasRole("survival", "member"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-LST-001")
	void notifiesEveryRegisteredAccountAndRoleAssignmentListener() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("multiple-account-listeners.sqlite"))) {
			UUID accountId = accounts.create("Before");
			List<UUID> firstAccountChanges = new java.util.ArrayList<>();
			List<UUID> secondAccountChanges = new java.util.ArrayList<>();
			AtomicInteger firstRoleChanges = new AtomicInteger();
			AtomicInteger secondRoleChanges = new AtomicInteger();
			accounts.addAccountChangeListener(firstAccountChanges::add);
			accounts.addAccountChangeListener(secondAccountChanges::add);
			accounts.addRoleAssignmentChangeListener(ignored -> firstRoleChanges.incrementAndGet());
			accounts.addRoleAssignmentChangeListener(ignored -> secondRoleChanges.incrementAndGet());

			accounts.setNickname(accountId, "After");
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "member", "Member", null);
			accounts.grantRole(accountId, "survival", "member");
			accounts.revokeRole(accountId, "survival", "member");

			assertEquals(List.of(accountId, accountId, accountId), firstAccountChanges);
			assertEquals(firstAccountChanges, secondAccountChanges);
			assertEquals(3, firstRoleChanges.get());
			assertEquals(3, secondRoleChanges.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-DI-002")
	void removesOnlyTheRequestedAccountServerRoleAndDiscordUnlinkListeners() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("listener-removal.sqlite"))) {
			UUID accountId = accounts.create("Listener");
			AtomicInteger removedAccountChanges = new AtomicInteger();
			AtomicInteger retainedAccountChanges = new AtomicInteger();
			AtomicInteger removedRoleChanges = new AtomicInteger();
			AtomicInteger retainedRoleChanges = new AtomicInteger();
			AtomicInteger removedServerChanges = new AtomicInteger();
			AtomicInteger retainedServerChanges = new AtomicInteger();
			AtomicInteger removedUnlinkChanges = new AtomicInteger();
			AtomicInteger retainedUnlinkChanges = new AtomicInteger();
			Consumer<UUID> removedAccountListener = ignored -> removedAccountChanges.incrementAndGet();
			Consumer<UUID> retainedAccountListener = ignored -> retainedAccountChanges.incrementAndGet();
			Consumer<String> removedRoleListener = ignored -> removedRoleChanges.incrementAndGet();
			Consumer<String> retainedRoleListener = ignored -> retainedRoleChanges.incrementAndGet();
			Consumer<String> removedUnlinkListener = ignored -> removedUnlinkChanges.incrementAndGet();
			Consumer<String> retainedUnlinkListener = ignored -> retainedUnlinkChanges.incrementAndGet();
			Runnable removedServerListener = removedServerChanges::incrementAndGet;
			Runnable retainedServerListener = retainedServerChanges::incrementAndGet;
			accounts.addAccountChangeListener(removedAccountListener);
			accounts.addAccountChangeListener(retainedAccountListener);
			accounts.addRoleAssignmentChangeListener(removedRoleListener);
			accounts.addRoleAssignmentChangeListener(retainedRoleListener);
			accounts.addServerChangeListener(removedServerListener);
			accounts.addServerChangeListener(retainedServerListener);
			accounts.addDiscordAccountUnlinkListener(removedUnlinkListener);
			accounts.addDiscordAccountUnlinkListener(retainedUnlinkListener);
			accounts.removeAccountChangeListener(removedAccountListener);
			accounts.removeRoleAssignmentChangeListener(removedRoleListener);
			accounts.removeServerChangeListener(removedServerListener);
			accounts.removeDiscordAccountUnlinkListener(removedUnlinkListener);

			accounts.setNickname(accountId, "Updated");
			accounts.registerServer("survival", "Survival");
			accounts.updateServerDisplayName("survival", "Survival SMP");
			accounts.registerRole("survival", "member", "Member", null);
			accounts.grantRole(accountId, "survival", "member");
			accounts.revokeRole(accountId, "survival", "member");
			accounts.link(accountId, "discord", "123456789012345678");
			accounts.unlink(accountId, "discord", "123456789012345678");

			assertEquals(0, removedAccountChanges.get());
			assertEquals(5, retainedAccountChanges.get());
			assertEquals(0, removedRoleChanges.get());
			assertEquals(3, retainedRoleChanges.get());
			assertEquals(0, removedServerChanges.get());
			assertEquals(2, retainedServerChanges.get());
			assertEquals(0, removedUnlinkChanges.get());
			assertEquals(1, retainedUnlinkChanges.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SES-001")
	void reconcilesSessionTransitionsAndRecoversInterruptedSessions() throws Exception {
		Path database = temporaryDirectory.resolve("player-sessions.sqlite");
		UUID firstPlayer = UUID.randomUUID();
		UUID continuingPlayer = UUID.randomUUID();
		UUID joiningPlayer = UUID.randomUUID();
		UUID interruptedPlayer = UUID.randomUUID();
		UUID firstUser;
		UUID continuingUser;
		UUID joiningUser;
		UUID interruptedUser;
		long startedAt = System.currentTimeMillis() - 10_000;
		try (AccountService accounts = new AccountService(database)) {
			firstUser = accounts.create("First");
			continuingUser = accounts.create("Continuing");
			joiningUser = accounts.create("Joining");
			interruptedUser = accounts.create("Interrupted");
			accounts.link(firstUser, "minecraft", firstPlayer.toString());
			accounts.link(continuingUser, "minecraft", continuingPlayer.toString());
			accounts.link(joiningUser, "minecraft", joiningPlayer.toString());
			accounts.link(interruptedUser, "minecraft", interruptedPlayer.toString());
			Map<UUID, String> firstSnapshot = playerIpAddresses(firstPlayer, continuingPlayer);
			firstSnapshot.put(firstPlayer, "203.0.113.42");
			accounts.updatePlayerSessions("survival", firstSnapshot, startedAt);
			accounts.updatePlayerSessions(
					"survival", playerIpAddresses(continuingPlayer, joiningPlayer), startedAt + 5_000);

			var firstSession = accounts.playerSessionHistory(firstUser).getFirst();
			assertEquals(firstUser, firstSession.userId());
			assertEquals(startedAt, firstSession.startedAtMillis());
			assertEquals("203.0.113.42", firstSession.ipAddress());
			assertFalse(firstSession.toString().contains("203.0.113.42"));
			assertEquals(startedAt + 5_000, firstSession.endedAtMillis());
			assertEquals(5_000, firstSession.durationMillis(startedAt + 8_000));
			assertNull(accounts.playerSessionHistory(continuingUser).getFirst().endedAtMillis());

			accounts.closePlayerSessions("survival", startedAt + 9_000);
			assertEquals(startedAt + 9_000,
					accounts.playerSessionHistory(continuingUser).getFirst().endedAtMillis());
			accounts.updatePlayerSessions("creative", playerIpAddresses(interruptedPlayer), startedAt + 10_000);
		}
		try (AccountService accounts = new AccountService(database)) {
			var interruptedSession = accounts.playerSessionHistory(interruptedUser).getFirst();
			assertEquals(startedAt + 10_000, interruptedSession.endedAtMillis());
			assertEquals(startedAt + 10_000, interruptedSession.lastSeenAtMillis());
		}
	}

	private static Map<UUID, String> playerIpAddresses(UUID... playerIds) {
		Map<UUID, String> addresses = new HashMap<>();
		for (UUID playerId : playerIds) {
			addresses.put(playerId, null);
		}
		return addresses;
	}

	@Test
	@Tag("TestID=VCS-UT-MNC-003")
	void resolvesRoleColorsOnlyForCompleteLinkedAccountMentions() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("mention-colors.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "member", "Member", "#55AAFF");
			UUID alex = accounts.create("Alex");
			accounts.link(alex, "discord", "123456789012345678");
			accounts.grantRole(alex, "survival", "member");

			assertEquals(Map.of("Alex", "#55AAFF"), accounts.mentionColors("Hi @aLeX!"));
			assertEquals(Map.of(), accounts.mentionColors("mail@Alex.example @Alexander"));
			assertEquals(Map.of(), accounts.mentionColors("No mention here"));
			assertEquals("#55AAFF", accounts.mentionSuggestions(
					new BaselineMentionQuery(UUID.randomUUID(), "Al")).suggestions().getFirst().roleColor());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-AUD-003")
	void persistsAdminActionsAndPrunesRecordsOlderThanRetention() throws Exception {
		Path database = temporaryDirectory.resolve("admin-audit.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			accounts.recordAdminAction(
					"account.delete", "{\"accountId\":\"user-id\"}", "success", "unauthenticated", "127.0.0.1");
			try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
					PreparedStatement statement = connection.prepareStatement("""
						INSERT INTO admin_action_audit (
							occurred_at, action, target, outcome, operator_identity, source_address
						) VALUES (?, ?, ?, ?, ?, ?)
						""")) {
				statement.setLong(1, System.currentTimeMillis() - 181L * 24 * 60 * 60 * 1000);
				statement.setString(2, "old.action");
				statement.setString(3, "{}");
				statement.setString(4, "failure");
				statement.setString(5, "unauthenticated");
				statement.setString(6, "127.0.0.1");
				statement.executeUpdate();
			}

			var entries = accounts.recentAdminActions();
			assertEquals(1, entries.size());
			assertEquals("account.delete", entries.get(0).action());
			assertEquals("success", entries.get(0).outcome());
			assertEquals("127.0.0.1", entries.get(0).sourceAddress());
		}
		try (AccountService accounts = new AccountService(database)) {
			assertEquals("account.delete", accounts.recentAdminActions().get(0).action());
		}
	}

	@Test
	@Tag("TestID:VCS-UT-ROL-001")
	void roleTablesUseSurrogateRoleIdentity() throws Exception {
		Path database = temporaryDirectory.resolve("surrogate-role-key.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole(null, "member", "Global Member", null);
			accounts.registerRole("survival", "member", "Server Member", null);
		}

		try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database)) {
			assertTrue(tableColumns(connection, "roles").contains("role_key"));
			assertTrue(tableColumns(connection, "user_roles").contains("role_key"));
			assertTrue(tableColumns(connection, "discord_role_mappings").contains("role_key"));
			assertEquals(Map.of("role_key", 1), primaryKeyColumns(connection, "roles"));
			assertEquals(Map.of("user_id", 1, "server_id", 2, "role_id", 3),
					primaryKeyColumns(connection, "user_roles"));
			assertEquals(Map.of(), primaryKeyColumns(connection, "discord_role_mappings"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SRV-003")
	void filtersMetricsForRegisteredLegacyImageShareServerButRejectsUnregisteredSources() throws Exception {
		Path database = temporaryDirectory.resolve("legacy-image-share-filter.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			accounts.registerServer("survival", "Survival");
			try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
					Statement statement = connection.createStatement()) {
				statement.executeUpdate("INSERT INTO servers(server_id, display_name, created_at) "
						+ "VALUES ('survival-image-share', 'Legacy Image Share', 1)");
			}
			long now = System.currentTimeMillis();
			accounts.recordChatRelayVolume("survival-image-share", "Minecraft", now, 1, 0);

			assertEquals(1, accounts.chatRelayVolume(0, now + 60_000, "survival-image-share").size());
			assertThrows(IllegalArgumentException.class,
					() -> accounts.chatRelayVolume(0, now + 60_000, "unknown-image-share"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SEC-001")
	void createsAccountDatabaseWithOwnerOnlyPosixPermissions() throws Exception {
		assumeTrue(Files.getFileAttributeView(temporaryDirectory, PosixFileAttributeView.class) != null,
				"POSIX permissions are not supported on this filesystem");
		Path databaseDirectory = temporaryDirectory.resolve("private-account-data");
		Path database = databaseDirectory.resolve("accounts.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			accounts.registerServer("survival", "Survival");
		}

		assertEquals(PosixFilePermissions.fromString("rwx------"),
				Files.getPosixFilePermissions(databaseDirectory));
		assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(database));
	}

	@Test
	@Tag("TestID=VCS-UT-ROL-002")
	void listsDefinedRolesEvenWhenTheyHaveNoAssignments() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("role-definitions.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole(null, "member", "Global Member", null);
			accounts.registerRole("survival", "helper", "Helper", null);

			assertEquals(Set.of(new RoleDefinition(null, "member"), new RoleDefinition("survival", "helper")),
					Set.copyOf(accounts.roleDefinitions()));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-STA-001")
	void statisticsCountDistinctDiscordAccountsAndConfiguredMappings() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("integration-stats.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "helper", "Helper", null);
			accounts.registerRole("survival", "member", "Member", null);
			accounts.linkDiscordChannel("survival/general", "111111111111111111",
					"222222222222222222", "webhook-token");
			accounts.linkDiscordRole("survival", "helper", "333333333333333333");
			accounts.setRoleParent("survival", "helper", "survival", "member");

			UUID firstLinkedAccount = accounts.create(null);
			accounts.link(firstLinkedAccount, "discord", "444444444444444444");
			UUID secondLinkedAccount = accounts.create(null);
			accounts.link(secondLinkedAccount, "discord", "555555555555555555");
			UUID minecraftOnlyAccount = accounts.create(null);
			accounts.link(minecraftOnlyAccount, "minecraft", "00000000-0000-0000-0000-000000000001");

			assertEquals(new BaselineStatistics(2, 1, 1, 1), accounts.statistics());
		}
	}

	@Test
	@Tag("TestID:VCS-UT-ACC-001")
	void deletingDiscordAccountRemovesMinecraftIdentityAndWhitelistRoles() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-account-removal.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "whitelist", "Whitelist", null);
			UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
			UUID accountId = accounts.create("Player");
			accounts.link(accountId, "discord", "444444444444444444");
			accounts.link(accountId, "minecraft", playerId.toString());
			accounts.grantRole(accountId, "survival", "whitelist");

			assertEquals(java.util.List.of(playerId), accounts.whitelistedMinecraftPlayers("survival"));
			assertTrue(accounts.deleteDiscordAccount("444444444444444444"));

			assertNull(accounts.find("minecraft", playerId.toString()));
			assertTrue(accounts.whitelistedMinecraftPlayers("survival").isEmpty());
			assertFalse(accounts.deleteDiscordAccount("444444444444444444"));
		}
	}

	@Test
	@Tag("TestID:VCS-UT-ACC-002")
	void ensuresDiscordOnlyAccountCreationIsIdempotent() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-import.sqlite"))) {
			String discordId = "123456789012345692";

			UUID accountId = accounts.ensureDiscordAccount(discordId);

			assertEquals(accountId, accounts.ensureDiscordAccount(discordId));
			assertEquals(accountId, accounts.find("discord", discordId).id());
			assertEquals(1, accounts.list().size());
		}
	}

	@Test
	void registeredServerNamesAndDiscordStatusChannelMappingsAreAvailable() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("status-servers.sqlite"))) {
			accounts.registerServer("survival", "Survival Server");

			assertEquals("Survival Server", accounts.serverDisplayNames().get("survival"));
			accounts.setDiscordStatusChannel("survival", "123456789012345678");
			assertEquals("123456789012345678", accounts.discordStatusChannels().get("survival"));
			accounts.removeDiscordStatusChannel("survival");
			assertFalse(accounts.discordStatusChannels().containsKey("survival"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-ACC-004")
	void linkingNewIdentityReplacesTheExistingIdentityOnThatPlatform() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("replace-platform-link.sqlite"))) {
			UUID accountId = accounts.create("Player");
			String previousMinecraftId = "00000000-0000-0000-0000-000000000004";
			String replacementMinecraftId = "00000000-0000-0000-0000-000000000005";
			accounts.link(accountId, "discord", "123456789012345678");
			accounts.link(accountId, "minecraft", previousMinecraftId);

			accounts.link(accountId, "minecraft", replacementMinecraftId);

			assertNull(accounts.find("minecraft", previousMinecraftId));
			assertEquals(accountId, accounts.find("minecraft", replacementMinecraftId).id());
			assertEquals(1, accounts.find(accountId).links().stream()
					.filter(link -> link.platform().equals("minecraft")).count());
			assertEquals(accountId, accounts.find("discord", "123456789012345678").id());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-ACC-008")
	void supportsUnofficialPlatformLinksWithLowercaseKebabCaseIds() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("unofficial-platform-links.sqlite"))) {
			UUID accountId = accounts.create("Player");
			accounts.link(accountId, "third-party", "  player/42  ");

			assertEquals(accountId, accounts.find("third-party", "player/42").id());
			String maximumLengthPlatformId = "a".repeat(128);
			accounts.link(accountId, maximumLengthPlatformId, "max-id-platform-player");
			assertEquals(accountId, accounts.find(maximumLengthPlatformId, "max-id-platform-player").id());
			assertThrows(IllegalArgumentException.class, () -> accounts.link(accountId, "Third-party", "id"));
			assertThrows(IllegalArgumentException.class, () -> accounts.link(accountId, "third_party", "id"));
			assertThrows(IllegalArgumentException.class, () -> accounts.link(accountId, "third--party", "id"));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.link(accountId, "a".repeat(129), "too-long-platform-id"));
			assertThrows(IllegalArgumentException.class, () -> accounts.link(accountId, "third-party", "   "));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.link(accountId, "third-party", "x".repeat(257)));

			accounts.unlink(accountId, "third-party", "player/42");
			assertNull(accounts.find("third-party", "player/42"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-ACC-005")
	void mergingAccountsKeepsOnlyTheSurvivingAccountsIdentityPerPlatform() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("merge-platform-links.sqlite"))) {
			UUID survivor = accounts.create("Survivor");
			UUID merged = accounts.create("Merged");
			String survivorMinecraftId = "00000000-0000-0000-0000-000000000006";
			String mergedMinecraftId = "00000000-0000-0000-0000-000000000007";
			accounts.link(survivor, "minecraft", survivorMinecraftId);
			accounts.link(merged, "minecraft", mergedMinecraftId);

			assertEquals(survivor, accounts.merge(survivor, merged));

			assertEquals(survivor, accounts.find("minecraft", survivorMinecraftId).id());
			assertNull(accounts.find("minecraft", mergedMinecraftId));
			assertEquals(1, accounts.find(survivor).links().stream()
					.filter(link -> link.platform().equals("minecraft")).count());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-ACC-003")
	void registeredServerPlatformsIncludeOnlyDistinctConnectedGamePlatforms() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("server-platforms.sqlite"))) {
			accounts.registerServer("minecraft-one", "Minecraft One");
			accounts.registerServer("minecraft-two", "Minecraft Two");
			accounts.registerServer("hytale-world", "Hytale World");
			accounts.registerServer("unconnected", "Unconnected Server");
			accounts.registerConnectedServer("minecraft-one", "Minecraft One", null, "minecraft");
			accounts.registerConnectedServer("minecraft-two", "Minecraft Two", null, "minecraft");
			accounts.registerConnectedServer("hytale-world", "Hytale World", null, "hytale");

			assertEquals(List.of("hytale", "minecraft"), accounts.registeredServerPlatforms());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CHN-001")
	void channelsUseNullableServerIdsAndGenerateDisplayNames() throws Exception {
		Path database = temporaryDirectory.resolve("channels.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			accounts.registerServer("survival", "Survival Games");

			assertEquals(new Channel(null, "general", "Global General"), findChannel(accounts, null, "general"));
			assertEquals(new Channel("survival", "general", "Survival Games General"),
					findChannel(accounts, "survival", "general"));
			assertEquals(new Channel("survival", "staff_chat", "Survival Games Staff chat"),
					accounts.createChannel("survival", "staff_chat", null));
			assertEquals(new Channel(null, "announcements", "Global Announcements"),
					accounts.createChannel(null, "announcements", null));
			accounts.updateChannelDisplayName(null, "general", "Community Chat");
		}
		try (AccountService accounts = new AccountService(database)) {
			assertEquals("Community Chat", findChannel(accounts, null, "general").displayName());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CHN-002")
	void channelDisplayNamesCanBeUpdatedAndChannelsDeleted() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("channel-management.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.updateChannelDisplayName("survival", "general", "Survival Chat");
			accounts.linkDiscordChannel("survival", "general", null,
					"123456789012345693", "123456789012345694", "webhook-token");

			assertEquals("Survival Chat", findChannel(accounts, "survival", "general").displayName());
			assertTrue(accounts.deleteChannel("survival", "general"));
			assertTrue(accounts.discordChannelMappings().isEmpty());
			assertFalse(accounts.channels().stream().anyMatch(channel -> "survival".equals(channel.serverId())
					&& channel.channelId().equals("general")));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-CHN-003")
	void linkingChannelCanSetItsDisplayName() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("channel-link-name.sqlite"))) {
			accounts.registerServer("survival", "Survival");

			accounts.linkDiscordChannel("survival", "general", "Survival Chat",
					"123456789012345691", "123456789012345692", "webhook-token");

			assertEquals("Survival Chat", findChannel(accounts, "survival", "general").displayName());
		}
	}

	@Test
	void mergingKeepsOldestAccountAndCombinesLinksNicknameAndRoles() throws Exception {
		Path database = temporaryDirectory.resolve("accounts.sqlite");
		UUID firstMinecraftId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID secondMinecraftId = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID survivor;

		try (AccountService accounts = new AccountService(database)) {
			accounts.registerServer("fabric-server", "Fabric Server");
			accounts.registerRole("fabric-server", "whitelist", "Whitelist", "#22CC88");
			accounts.registerRole("fabric-server", "chat", "Chat", null);
			UUID oldest = accounts.create("Oldest Nick");
			UUID newer = accounts.create("Newer Nick");
			accounts.link(oldest, "minecraft", firstMinecraftId.toString());
			accounts.link(newer, "minecraft", secondMinecraftId.toString());
			accounts.link(newer, "discord", "123456789012345678");
			accounts.grantRole(oldest, "fabric-server", "whitelist");
			accounts.grantRole(newer, "fabric-server", "chat");

			survivor = accounts.merge(newer, oldest);

			assertEquals(oldest, survivor);
			assertNull(accounts.find(newer));
			assertEquals("Oldest Nick", accounts.find(survivor).nickname());
			assertTrue(accounts.find("minecraft", firstMinecraftId).hasRole("fabric-server", "whitelist"));
			assertNull(accounts.find("minecraft", secondMinecraftId));
			assertTrue(accounts.find(survivor).hasRole("fabric-server", "chat"));
			assertFalse(accounts.find("minecraft", firstMinecraftId).hasRole("another-server", "chat"));
			assertNull(accounts.find("minecraft", UUID.randomUUID()));
			assertEquals("Oldest Nick", accounts.nicknameForMinecraft(firstMinecraftId, "Fallback"));
			assertEquals("Fallback", accounts.nicknameForMinecraft(secondMinecraftId, "Fallback"));
			assertEquals(1, accounts.minecraftNicknames().size());
			assertEquals(1, accounts.list().size());
		}

		try (AccountService accounts = new AccountService(database)) {
			Account persisted = accounts.find(survivor);
			assertNotNull(persisted);
			assertEquals(2, persisted.links().size());
			assertEquals(2, persisted.roles().size());
			assertEquals("Oldest Nick", persisted.nickname());
			UserRole whitelistRole = persisted.roles().stream()
					.filter(role -> role.roleId().equals("whitelist"))
					.findFirst()
					.orElseThrow();
			assertEquals("Whitelist", whitelistRole.displayName());
			assertEquals("#22CC88", whitelistRole.color());
		}
	}

	@Test
	@Tag("TestID:VCS-UT-DRS-001")
	void grantRoleIfAbsentAssignsAccountRoleOnlyOnce() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-role-grants.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "member", "Member", null);
			UUID accountId = accounts.create(null);
			accounts.link(accountId, "discord", "123456789012345678");

			assertTrue(accounts.grantRoleIfAbsent(accountId, "survival", "member"));
			assertFalse(accounts.grantRoleIfAbsent(accountId, "survival", "member"));
			assertTrue(accounts.find("discord", "123456789012345678").hasRole("survival", "member"));
		}
	}

	@Test
	@Tag("TestID:VCS-UT-DRL-001")
	void discordRoleMappingsSupportGlobalRoles() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("global-discord-role.sqlite"))) {
			accounts.registerRole(null, "member", "Member", null);
			UUID accountId = accounts.create(null);
			accounts.link(accountId, "discord", "123456789012345679");
			accounts.grantRole(accountId, null, "member");

			assertFalse(accounts.linkDiscordRole(null, "member", "123456789012345680"));
			assertEquals(java.util.Map.of("*/member", "123456789012345680"), accounts.discordRoleMappings());
			assertTrue(accounts.find(accountId).hasRole("survival", "member"));
		}
	}

	@Test
	void rolesRequireRegisteredServerAndHaveUniqueScopedIds() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("roles.sqlite"))) {
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerRole("fabric-server", "whitelist", "Whitelist", null));
			accounts.registerServer("fabric-server", "Fabric Server");
			accounts.registerRole("fabric-server", "whitelist", "Whitelist", null);
			accounts.registerServer("neoforge-server", "NeoForge Server");
			accounts.registerRole("neoforge-server", "whitelist", "Whitelist", null);
			UUID user = accounts.create(null);
			assertThrows(IllegalArgumentException.class,
					() -> accounts.grantRole(user, "fabric-server", "chat"));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerRole("fabric-server", "whitelist", "Duplicate", null));
			accounts.registerRole(null, "global-whitelist", "Global Whitelist", null);
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerRole(null, "global-whitelist", "Duplicate Global", null));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerRole("fabric-server", "bad_role", "Invalid", null));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerRole("fabric-server", "bad-color", "Invalid", "red"));
			accounts.grantRole(user, "neoforge-server", "whitelist");
			assertTrue(accounts.find(user).hasRole("neoforge-server", "whitelist"));
			assertFalse(accounts.find(user).hasRole("fabric-server", "whitelist"));
		}
	}

	@Test
	void ensureRoleCreatesMissingRoleAndPreservesExistingDefinition() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("ensure-role.sqlite"))) {
			accounts.registerServer("fabric-server", "Fabric Server");

			assertTrue(accounts.ensureRole("fabric-server", "moderator", "Moderator", "#12AB34"));
			assertFalse(accounts.ensureRole("fabric-server", "moderator", "Changed Name", "#ABCDEF"));
			UUID user = accounts.create(null);
			accounts.grantRole(user, "fabric-server", "moderator");

			var assignedRole = accounts.find(user).roles().getFirst();
			assertEquals("Moderator", assignedRole.displayName());
			assertEquals("#12AB34", assignedRole.color());
		}
	}

	@Test
	void synchronizeRoleDefinitionUpdatesNameAndColorWithoutChangingPriority() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("sync-role.sqlite"))) {
			accounts.registerServer("fabric-server", "Fabric Server");
			accounts.registerRole("fabric-server", "moderator", "Old Name", "#123456", 12);

			assertTrue(accounts.synchronizeRoleDefinition(
					"fabric-server", "moderator", "Discord Name", "#ABCDEF"));
			assertFalse(accounts.synchronizeRoleDefinition(
					"fabric-server", "moderator", "Discord Name", "#ABCDEF"));
			UUID user = accounts.create(null);
			accounts.grantRole(user, "fabric-server", "moderator");

			var role = accounts.find(user).roles().getFirst();
			assertEquals("Discord Name", role.displayName());
			assertEquals("#ABCDEF", role.color());
			assertEquals(12, role.priority());
		}
	}

	@Test
	void highestPriorityRoleControlsMinecraftNameColor() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("role-colors.sqlite"))) {
			UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000456");
			accounts.registerServer("fabric-server", "Fabric Server");
			accounts.registerRole("fabric-server", "member", "Member", "#123456", 10);
			accounts.registerRole("fabric-server", "admin", "Admin", "#ABCDEF", 20);
			accounts.registerRole("fabric-server", "owner", "Owner", null, 30);
			UUID user = accounts.create("Alex");
			accounts.link(user, "minecraft", minecraftId.toString());
			accounts.grantRole(user, "fabric-server", "member");
			accounts.grantRole(user, "fabric-server", "admin");

			var supplied = new eu.hexasis.baseline.protocol.BaselineUser(
					minecraftId, "Alex", java.util.Map.of("minecraft", minecraftId.toString()), "#000000");
			assertEquals("#ABCDEF", accounts.resolveChatUser(supplied).roleColor());
			assertEquals(java.util.Map.of(minecraftId, "#ABCDEF"), accounts.minecraftRoleColors());
			assertEquals("#ABCDEF", accounts.roleColorForMinecraft(minecraftId));

			accounts.grantRole(user, "fabric-server", "owner");
			assertEquals("#FFFFFF", accounts.resolveChatUser(supplied).roleColor());
			assertTrue(accounts.minecraftRoleColors().isEmpty());
			assertNull(accounts.roleColorForMinecraft(minecraftId));
		}
	}

	@Test
	void linkedExternalIdentityCannotBeClaimedByAnotherAccount() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("links.sqlite"))) {
			UUID first = accounts.create(null);
			UUID second = accounts.create(null);
			String minecraftId = "00000000-0000-0000-0000-000000000003";
			String secondMinecraftId = "00000000-0000-0000-0000-000000000008";
			accounts.link(first, "minecraft", minecraftId);
			accounts.link(first, "discord", "123456789012345678");
			accounts.link(second, "minecraft", secondMinecraftId);

			assertThrows(IllegalArgumentException.class,
					() -> accounts.link(second, "minecraft", minecraftId));
			assertEquals(first, accounts.find("MINECRAFT", minecraftId).id());
			assertEquals(second, accounts.find("minecraft", secondMinecraftId).id());
			assertEquals(first, accounts.find("discord", "123456789012345678").id());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-ACC-007")
	void migrationKeepsTheMostRecentlyLinkedIdentityPerPlatform() throws Exception {
		Path database = temporaryDirectory.resolve("duplicate-platform-link-migration.sqlite");
		UUID accountId;
		String previousMinecraftId = "00000000-0000-0000-0000-000000000009";
		String latestMinecraftId = "00000000-0000-0000-0000-000000000010";
		try (AccountService accounts = new AccountService(database)) {
			accountId = accounts.create("Player");
			accounts.link(accountId, "minecraft", previousMinecraftId);
		}

		try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
				Statement statement = connection.createStatement()) {
			statement.execute("DROP INDEX user_links_by_user_platform");
			statement.execute("UPDATE user_links SET linked_at = 10 WHERE external_id = '"
					+ previousMinecraftId + "'");
			try (PreparedStatement insertLink = connection.prepareStatement("""
					INSERT INTO user_links(platform, external_id, user_id, linked_at)
					VALUES ('minecraft', ?, ?, 20)
					""")) {
				insertLink.setString(1, latestMinecraftId);
				insertLink.setString(2, accountId.toString());
				insertLink.executeUpdate();
			}
			statement.execute("PRAGMA user_version = 1");
		}

		try (AccountService accounts = new AccountService(database)) {
			assertNull(accounts.find("minecraft", previousMinecraftId));
			assertEquals(accountId, accounts.find("minecraft", latestMinecraftId).id());
		}
		try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
				PreparedStatement insertLink = connection.prepareStatement("""
						INSERT INTO user_links(platform, external_id, user_id, linked_at)
						VALUES ('minecraft', '00000000-0000-0000-0000-000000000011', ?, 30)
						""")) {
			insertLink.setString(1, accountId.toString());
			assertThrows(SQLException.class, insertLink::executeUpdate);
		}
	}

	@Test
	void discordNicknameChangesAreStoredForLinkedAccounts() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-nicknames.sqlite"))) {
			UUID accountId = accounts.create(null);
			accounts.link(accountId, "discord", "123456789012345690");

			assertTrue(accounts.updateDiscordNickname("123456789012345690", "Player Nick"));
			assertEquals("Player Nick", accounts.find(accountId).nickname());
			assertTrue(accounts.updateDiscordNickname("123456789012345690", "Global Display"));
			assertEquals("Global Display", accounts.find(accountId).nickname());
			assertFalse(accounts.updateDiscordNickname("123456789012345691", "Unlinked"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-003")
	void migratesExistingAccountLinksToSupportHytalePlatform() throws Exception {
		Path database = temporaryDirectory.resolve("hytale-links-migration.sqlite");
		UUID accountId;
		UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000920");
		try (AccountService accounts = new AccountService(database)) {
			accountId = accounts.create("Existing User");
			accounts.link(accountId, "minecraft", minecraftId.toString());
			accounts.registerServer("legacy-server", "Legacy Server");
		}
		try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
				Statement statement = connection.createStatement()) {
			statement.execute("PRAGMA foreign_keys = OFF");
			statement.execute("ALTER TABLE user_links RENAME TO user_links_with_hytale");
			statement.execute("""
					CREATE TABLE user_links (
						platform TEXT NOT NULL CHECK (platform IN ('minecraft', 'discord')),
						external_id TEXT NOT NULL,
						user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
						linked_at INTEGER NOT NULL,
						PRIMARY KEY (platform, external_id)
					)
					""");
			statement.execute("""
					INSERT INTO user_links(platform, external_id, user_id, linked_at)
					SELECT platform, external_id, user_id, linked_at FROM user_links_with_hytale
					""");
			statement.execute("DROP TABLE user_links_with_hytale");
			statement.execute("CREATE INDEX user_links_by_user ON user_links(user_id)");
			statement.execute("ALTER TABLE servers DROP COLUMN platform");
			statement.execute("PRAGMA user_version = 1");
		}

		try (AccountService accounts = new AccountService(database)) {
			UUID hytaleId = UUID.fromString("00000000-0000-0000-0000-000000000921");
			accounts.link(accountId, "hytale", hytaleId.toString());
			accounts.link(accountId, "third-party", "legacy/player");
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerConnectedServer("legacy-server", "Legacy Server", null, "hytale"));
			accounts.registerConnectedServer("legacy-server", "Legacy Server", null, "minecraft");
			assertEquals(accountId, accounts.find("minecraft", minecraftId.toString()).id());
			assertEquals(accountId, accounts.find("hytale", hytaleId.toString()).id());
			assertEquals(accountId, accounts.find("third-party", "legacy/player").id());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-002")
	void linksHytaleIdentityAndKeepsWhitelistProfilesAndLoginChecksPlatformScoped() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("hytale-links.sqlite"))) {
			String serverId = "hytale-world";
			UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000910");
			UUID accountId = accounts.create("Hytale Nickname");
			accounts.registerServer(serverId, "Hytale World");
			accounts.registerRole(serverId, "whitelist", "Whitelist", null);
			accounts.link(accountId, "hytale", playerId.toString());
			accounts.grantRole(accountId, serverId, "whitelist");

			BaselinePlayerLoginRequest hytaleRequest = new BaselinePlayerLoginRequest(
					UUID.randomUUID(), playerId, "Hytale Guest", "hytale");
			var hytaleResult = accounts.checkPlayerLogin(hytaleRequest, serverId);
			BaselinePlayerLoginRequest minecraftRequest = new BaselinePlayerLoginRequest(
					UUID.randomUUID(), playerId, "MinecraftGuest");

			assertEquals(accountId, accounts.find("hytale", playerId.toString()).id());
			assertEquals(List.of(playerId),
					accounts.whitelistedPlayers("hytale", serverId, null, "whitelist"));
			assertTrue(hytaleResult.whitelisted());
			assertEquals("Hytale Nickname", hytaleResult.nickname());
			assertEquals("hytale", hytaleResult.platform());
			assertFalse(accounts.checkPlayerLogin(minecraftRequest, serverId).whitelisted());
		}
	}

	@Test
	void discordMinecraftLinkCreatesAccountAndReusesExistingMinecraftAccount() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-links.sqlite"))) {
			UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000910");
			UUID discordId = accounts.linkDiscordToMinecraft("123456789012345678", minecraftId);

			assertEquals(discordId, accounts.find("discord", "123456789012345678").id());
			assertEquals(discordId, accounts.find("minecraft", minecraftId).id());
			assertEquals(1, accounts.list().size());

			UUID otherMinecraftId = UUID.fromString("00000000-0000-0000-0000-000000000911");
			UUID existingAccount = accounts.create("Existing");
			accounts.link(existingAccount, "minecraft", otherMinecraftId.toString());
			assertEquals(existingAccount,
					accounts.linkDiscordToMinecraft("123456789012345679", otherMinecraftId));
			assertEquals(existingAccount,
					accounts.find("discord", "123456789012345679").id());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-ACC-006")
	void discordMinecraftLinkReplacesTheAccountsPreviousMinecraftIdentity() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-replace-platform.sqlite"))) {
			String discordId = "123456789012345681";
			UUID accountId = accounts.create("Player");
			UUID previousMinecraftId = UUID.fromString("00000000-0000-0000-0000-000000000914");
			UUID replacementMinecraftId = UUID.fromString("00000000-0000-0000-0000-000000000915");
			accounts.link(accountId, "discord", discordId);
			accounts.link(accountId, "minecraft", previousMinecraftId.toString());

			var result = accounts.linkDiscordToMinecraftWithResult(discordId, replacementMinecraftId);

			assertEquals(accountId, result.accountId());
			assertNull(result.replacedAccountId());
			assertNull(accounts.find("minecraft", previousMinecraftId.toString()));
			assertEquals(accountId, accounts.find("minecraft", replacementMinecraftId.toString()).id());
			assertEquals(1, accounts.find(accountId).links().stream()
					.filter(link -> link.platform().equals("minecraft")).count());
		}
	}

	@Test
	void discordMinecraftLinkReplacesConflictingMinecraftLinkWithDiscordAccount() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-conflicts.sqlite"))) {
			UUID first = accounts.create(null);
			UUID second = accounts.create(null);
			String discordId = "123456789012345680";
			UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000912");
			accounts.link(first, "discord", discordId);
			accounts.link(second, "minecraft", minecraftId.toString());

			var result = accounts.linkDiscordToMinecraftWithResult(discordId, minecraftId);
			assertEquals(first, result.accountId());
			assertEquals(second, result.replacedAccountId());
			assertEquals(2, accounts.list().size());
			assertNull(accounts.find("minecraft", UUID.fromString("00000000-0000-0000-0000-000000000913")));
			assertEquals(first, accounts.find("discord", discordId).id());
			assertEquals(first, accounts.find("minecraft", minecraftId).id());
		}
	}

	@Test
	void discordMappingsPersistChannelAndServerScopedRole() throws Exception {
		Path database = temporaryDirectory.resolve("discord-mappings.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "moderator", "Moderator", null);
			accounts.registerServer("new", "New");
			assertEquals("Survival", accounts.serverDisplayName("survival"));
			assertFalse(accounts.linkDiscordChannel(
					"baseline/general", "123456789012345681", "123456789012345684", "global-webhook-token"));
			assertFalse(accounts.linkDiscordChannel(
					"survival/general", "123456789012345682", "123456789012345685", "survival-webhook-token"));
			assertFalse(accounts.linkDiscordRole("survival", "moderator", "123456789012345683"));

			assertTrue(accounts.linkDiscordChannel(
					"baseline/general", "123456789012345686", "123456789012345687", "replacement-token"));
			assertTrue(accounts.linkDiscordChannel(
					"new/general", "123456789012345682", "123456789012345688", "transferred-token"));

			accounts.registerRole("survival", "member", "Member", null);
			assertTrue(accounts.linkDiscordRole("survival", "moderator", "123456789012345689"));
			assertTrue(accounts.linkDiscordRole("survival", "member", "123456789012345689"));
			assertTrue(accounts.isRegisteredServer("survival"));
		}
		try (AccountService accounts = new AccountService(database)) {
			var channelMappings = accounts.discordChannelMappings();
			assertEquals("123456789012345686", channelMappings.get("*/general").channelId());
			assertEquals("123456789012345687", channelMappings.get("*/general").webhookId());
			assertEquals("replacement-token", channelMappings.get("*/general").webhookToken());
			assertEquals("123456789012345682", channelMappings.get("new/general").channelId());
			assertEquals("123456789012345688", channelMappings.get("new/general").webhookId());
			assertEquals("transferred-token", channelMappings.get("new/general").webhookToken());
			assertEquals(java.util.Map.of(
					"survival/member", "123456789012345689"), accounts.discordRoleMappings());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-005")
	void globalAndServerWhitelistRolesProduceServerSpecificAllowLists() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("whitelist-roles.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerServer("creative", "Creative");
			accounts.registerRole(null, "whitelist", "Global Whitelist", null);
			accounts.registerRole("survival", "whitelist", "Survival Whitelist", null);
			UUID globallyAllowed = UUID.fromString("00000000-0000-0000-0000-000000000921");
			UUID survivalOnly = UUID.fromString("00000000-0000-0000-0000-000000000922");
			UUID globalAccount = accounts.create("Global Player");
			UUID survivalAccount = accounts.create("Survival Player");
			accounts.link(globalAccount, "minecraft", globallyAllowed.toString());
			accounts.link(survivalAccount, "minecraft", survivalOnly.toString());
			accounts.grantRole(globalAccount, null, "whitelist");
			accounts.grantRole(survivalAccount, "survival", "whitelist");

			assertTrue(accounts.find(globalAccount).hasRole("survival", "whitelist"));
			assertTrue(accounts.find(globalAccount).hasRole("creative", "whitelist"));
			assertTrue(accounts.find(survivalAccount).hasRole("survival", "whitelist"));
			assertFalse(accounts.find(survivalAccount).hasRole("creative", "whitelist"));
			assertEquals(java.util.Set.of(globallyAllowed, survivalOnly),
					java.util.Set.copyOf(accounts.whitelistedMinecraftPlayers("survival")));
			assertEquals(java.util.List.of(globallyAllowed), accounts.whitelistedMinecraftPlayers("creative"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-AUT-002")
	void registeredServerTokensAuthenticateAndCanBeRotated() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("server-tokens.sqlite"))) {
			String token = accounts.registerServer("survival", "Survival");

			assertEquals("survival", accounts.authenticateServer(token));
			assertNull(accounts.authenticateServer("incorrect-token"));
			assertNull(accounts.authenticateServer(null));
			String rotatedToken = accounts.createServerToken("survival");
			assertNull(accounts.authenticateServer(token));
			assertEquals("survival", accounts.authenticateServer(rotatedToken));
			assertThrows(IllegalArgumentException.class, () -> accounts.createServerToken("unregistered"));
		}
	}

	@Test
	void serviceValidatesUserSuppliedAccountData() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("validation.sqlite"))) {
			UUID user = accounts.create(null);
			assertThrows(IllegalArgumentException.class, () -> accounts.create(" leading"));
			assertThrows(IllegalArgumentException.class, () -> accounts.setNickname(user, "trailing "));
			assertThrows(IllegalArgumentException.class, () -> accounts.link(user, "Steam", "123"));
			assertThrows(IllegalArgumentException.class, () -> accounts.link(user, "minecraft", "not-a-uuid"));
			assertThrows(IllegalArgumentException.class, () -> accounts.registerServer("Bad_ID", "Server"));
			assertThrows(IllegalArgumentException.class, () -> accounts.merge(user, UUID.randomUUID()));
		}
	}

	@Test
	@Tag("TestID:VCS-UT-NCK-001")
	void rejectsNicknamesThatAreAtLeastNinetyPercentSimilar() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("nickname-similarity.sqlite"))) {
			UUID existing = accounts.create("abcdefghij");
			UUID otherAccount = accounts.create(null);

			assertThrows(IllegalArgumentException.class, () -> accounts.create("abcdefghiX"));
			assertThrows(IllegalArgumentException.class, () -> accounts.setNickname(otherAccount, "abcdefghiX"));
			accounts.setNickname(existing, "abcdefghij");
			assertEquals("abcdefgXYZ", accounts.find(accounts.create("abcdefgXYZ")).nickname());
		}
	}

	@Test
	@Tag("TestID:VCS-UT-NCK-002")
	void nicknameSimilarityTreatsZeroAsLetterOAcrossNicknameWritePaths() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("nickname-lookalikes.sqlite"))) {
			accounts.create("CoolPlayer");
			UUID manualAccount = accounts.create(null);
			UUID discordAccount = accounts.create(null);
			accounts.link(discordAccount, "discord", "123456789012345690");

			assertThrows(IllegalArgumentException.class, () -> accounts.create("C00lPlayer"));
			assertThrows(IllegalArgumentException.class, () -> accounts.setNickname(manualAccount, "C00lPlayer"));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.updateDiscordNickname("123456789012345690", "C00lPlayer"));
			accounts.setNickname(manualAccount, "CoolPlayer_2");
			assertEquals("CoolPlayer_2", accounts.find(manualAccount).nickname());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-AUT-003")
	void connectedServerProfilePictureRequiresPriorRegistration() throws Exception {
		Path database = temporaryDirectory.resolve("server-profile.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerConnectedServer(
							"fabric-server", "Fabric Server", "https://example.com/fabric.png"));
			accounts.registerServer("fabric-server", "Fabric Server");
			accounts.registerConnectedServer(
					"fabric-server", "Fabric Server", "https://example.com/fabric.png");
			assertEquals("https://example.com/fabric.png",
					accounts.serverProfilePictureUrl("fabric-server"));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerConnectedServer("bad-server", "Bad Server", "javascript:alert(1)"));
			accounts.updateServerProfilePictureUrl("fabric-server", null);
			assertNull(accounts.serverProfilePictureUrl("fabric-server"));
		}
		try (AccountService accounts = new AccountService(database)) {
			assertNull(accounts.serverProfilePictureUrl("fabric-server"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-AUT-004")
	void connectedServerPreservesRegisteredProfilePictureWhenConnectionOmitsOne() throws Exception {
		try (AccountService accounts = new AccountService(
				temporaryDirectory.resolve("server-profile-preserved.sqlite"))) {
			String profilePictureUrl = "https://example.com/registered.png";
			accounts.registerServer("fabric-server", "Fabric Server", profilePictureUrl);

			accounts.registerConnectedServer("fabric-server", "Fabric Server", null);

			assertEquals(profilePictureUrl, accounts.serverProfilePictureUrl("fabric-server"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-AUT-005")
	void connectedServerRefreshesDisplayNameAndProfilePicture() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("connected-server-info.sqlite"))) {
			accounts.registerServer("fabric-server", "Initial Name", "https://example.com/initial.png");

			accounts.registerConnectedServer(
					"fabric-server", "Updated Name", "https://example.com/updated.png");

			assertEquals("Updated Name", accounts.serverDisplayName("fabric-server"));
			assertEquals("https://example.com/updated.png", accounts.serverProfilePictureUrl("fabric-server"));
		}
	}

	@Test
	void chatUserResolvesToBaselineAccountAndLinkedIdentities() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("chat-user.sqlite"))) {
			UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000123");
			UUID baselineId = accounts.create("Account Nick");
			accounts.link(baselineId, "minecraft", minecraftId.toString());

			var resolved = accounts.resolveChatUser(new eu.hexasis.baseline.protocol.BaselineUser(
					minecraftId, "MinecraftName", java.util.Map.of("minecraft", minecraftId.toString())));

			assertEquals(baselineId, resolved.id());
			assertEquals("Account Nick", resolved.nickname());
			assertEquals(java.util.Map.of("minecraft", minecraftId.toString()), resolved.links());
			assertEquals("#FFFFFF", resolved.roleColor());
		}
	}

	private Channel findChannel(AccountService accounts, String serverId, String channelId) throws SQLException {
		return accounts.channels().stream()
				.filter(channel -> java.util.Objects.equals(serverId, channel.serverId())
						&& channel.channelId().equals(channelId))
				.findFirst()
				.orElseThrow();
	}

	private Set<String> tableColumns(Connection connection, String table) throws SQLException {
		Set<String> columns = new HashSet<>();
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
			while (result.next()) {
				columns.add(result.getString("name"));
			}
		}
		return columns;
	}

	private Map<String, Integer> primaryKeyColumns(Connection connection, String table) throws SQLException {
		Map<String, Integer> columns = new HashMap<>();
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
			while (result.next()) {
				int primaryKeyPosition = result.getInt("pk");
				if (primaryKeyPosition != 0) {
					columns.put(result.getString("name"), primaryKeyPosition);
				}
			}
		}
		return columns;
	}
}
