package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.MinecraftUsernameResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
			JsonObject missingUsernameFields = new JsonObject();
			missingUsernameFields.addProperty("accountId", accountId.toString());
			missingUsernameFields.addProperty("minecraftUsername", "UnknownName");
			assertThrows(IllegalArgumentException.class,
					() -> service.perform("account.linkUsername", missingUsernameFields));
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
			service.perform("server.delete", serverFields);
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

	private CentralAdminPanelService createService(AccountService accounts) {
		BaselineServer server = new BaselineServer("127.0.0.1", 25579, 25580,
				new ChatScopeConfiguration("baseline", "general"), accounts,
				new Configuration(false, null, null, Set.of(), null, null));
		return new CentralAdminPanelService(accounts, server, () -> null);
	}

	private CentralAdminPanelService createService(AccountService accounts, MinecraftUsernameResolver resolver) {
		BaselineServer server = new BaselineServer("127.0.0.1", 25579, 25580,
				new ChatScopeConfiguration("baseline", "general"), accounts,
				new Configuration(false, null, null, Set.of(), null, null));
		return new CentralAdminPanelService(accounts, server, () -> null, resolver);
	}
}