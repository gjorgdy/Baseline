package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.stores.AccountService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AccountRoleHierarchyTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-PRL-001")
	void childRoleInheritsParentAndRevokingParentRemovesChildAssignments() throws Exception {
		UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("role-parent.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "whitelist", "Whitelist", null);
			accounts.registerRole("survival", "helper", "Helper", null);
			UUID accountId = accounts.create("Player");
			accounts.link(accountId, "minecraft", minecraftId.toString());
			accounts.grantRole(accountId, "survival", "helper");

			assertTrue(accounts.setRoleParent("survival", "helper", "survival", "whitelist"));

			Account account = accounts.find(accountId);
			assertTrue(account.hasRole("survival", "whitelist"));
			assertEquals(Set.of("helper", "whitelist"), account.roles().stream()
					.map(role -> role.roleId()).collect(Collectors.toSet()));
			assertEquals(java.util.List.of(minecraftId), accounts.whitelistedMinecraftPlayers("survival"));

			accounts.revokeRole(accountId, "survival", "whitelist");

			assertFalse(accounts.find(accountId).hasRole("survival", "helper"));
			assertFalse(accounts.find(accountId).hasRole("survival", "whitelist"));
			assertTrue(accounts.whitelistedMinecraftPlayers("survival").isEmpty());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-001")
	void removingWhitelistAccessPreservesUnrelatedAndOtherServerRoles() throws Exception {
		UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000003");
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("whitelist-removal.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerServer("creative", "Creative");
			accounts.registerRole(null, "whitelist", "Global Whitelist", null);
			accounts.registerRole("survival", "member", "Member", null);
			accounts.registerRole("survival", "chat", "Chat", null);
			accounts.registerRole("creative", "whitelist", "Creative Whitelist", null);
			accounts.setRoleParent("survival", "member", null, "whitelist");
			UUID accountId = accounts.create("Player");
			accounts.link(accountId, "minecraft", minecraftId.toString());
			accounts.grantRole(accountId, "survival", "member");
			accounts.grantRole(accountId, "survival", "chat");
			accounts.grantRole(accountId, "creative", "whitelist");

			assertEquals(java.util.List.of(minecraftId), accounts.whitelistedMinecraftPlayers("survival"));
			assertTrue(accounts.revokeWhitelistAccess(accountId, "survival"));

			Account account = accounts.find(accountId);
			assertFalse(account.hasRole("survival", "whitelist"));
			assertTrue(account.hasRole("survival", "chat"));
			assertTrue(account.hasRole("creative", "whitelist"));
			assertTrue(accounts.whitelistedMinecraftPlayers("survival").isEmpty());
			assertEquals(java.util.List.of(minecraftId), accounts.whitelistedMinecraftPlayers("creative"));
			assertFalse(accounts.revokeWhitelistAccess(accountId, "survival"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-PRL-002")
	void parentRoleRelationsRejectCyclesAndCrossScopeParents() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("role-parent-validation.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerServer("creative", "Creative");
			accounts.registerRole("survival", "parent", "Parent", null);
			accounts.registerRole("survival", "child", "Child", null);
			accounts.registerRole("creative", "local", "Local", null);
			accounts.registerRole(null, "global", "Global", null);

			accounts.setRoleParent("survival", "child", "survival", "parent");

			assertThrows(IllegalArgumentException.class,
					() -> accounts.setRoleParent("survival", "parent", "survival", "child"));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.setRoleParent("survival", "child", "creative", "local"));
			assertTrue(accounts.setRoleParent("survival", "child", null, "global"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-DSY-001")
	void unlinkingDiscordPreservesMinecraftAccountAndAcceptsDiscordDisplayNames() throws Exception {
		UUID minecraftId = UUID.fromString("00000000-0000-0000-0000-000000000002");
		String discordId = "123456789012345678";
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("discord-unlink.sqlite"))) {
			accounts.registerServer("survival", "Survival");
			accounts.registerRole("survival", "member", "Member", null);
			UUID accountId = accounts.create(null);
			accounts.link(accountId, "minecraft", minecraftId.toString());
			accounts.link(accountId, "discord", discordId);
			accounts.grantRole(accountId, "survival", "member");

			assertTrue(accounts.updateDiscordNickname(discordId, "Zoë 🌟"));
			accounts.unlink(accountId, "discord", discordId);

			assertNull(accounts.find("discord", discordId));
			assertEquals(accountId, accounts.find("minecraft", minecraftId).id());
			assertEquals("Zoë 🌟", accounts.find(accountId).nickname());
			assertTrue(accounts.find(accountId).hasRole("survival", "member"));
		}
	}
}