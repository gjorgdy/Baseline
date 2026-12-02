package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.UserRole;
import eu.hexasis.baseline.central.stores.AccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AccountServiceTest {
	@TempDir
	Path temporaryDirectory;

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
			assertTrue(accounts.find("minecraft", secondMinecraftId).hasRole("fabric-server", "chat"));
			assertFalse(accounts.find("minecraft", firstMinecraftId).hasRole("another-server", "chat"));
			assertNull(accounts.find("minecraft", UUID.randomUUID()));
			assertEquals("Oldest Nick", accounts.nicknameForMinecraft(firstMinecraftId, "Fallback"));
			assertEquals("Oldest Nick", accounts.nicknameForMinecraft(secondMinecraftId, "Fallback"));
			assertEquals(2, accounts.minecraftNicknames().size());
			assertEquals(1, accounts.list().size());
		}

		try (AccountService accounts = new AccountService(database)) {
			Account persisted = accounts.find(survivor);
			assertNotNull(persisted);
			assertEquals(3, persisted.links().size());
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
	void linkedExternalIdentityCannotBeClaimedByAnotherAccount() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("links.sqlite"))) {
			UUID first = accounts.create(null);
			UUID second = accounts.create(null);
			String minecraftId = "00000000-0000-0000-0000-000000000003";
			accounts.link(first, "minecraft", minecraftId);
			accounts.link(first, "discord", "123456789012345678");

			assertThrows(IllegalArgumentException.class,
					() -> accounts.link(second, "minecraft", minecraftId));
			assertEquals(first, accounts.find("MINECRAFT", minecraftId).id());
			assertEquals(first, accounts.find("discord", "123456789012345678").id());
		}
	}

	@Test
	void serviceValidatesUserSuppliedAccountData() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("validation.sqlite"))) {
			UUID user = accounts.create(null);
			assertThrows(IllegalArgumentException.class, () -> accounts.create(" leading"));
			assertThrows(IllegalArgumentException.class, () -> accounts.setNickname(user, "trailing "));
			assertThrows(IllegalArgumentException.class, () -> accounts.link(user, "steam", "123"));
			assertThrows(IllegalArgumentException.class, () -> accounts.link(user, "minecraft", "not-a-uuid"));
			assertThrows(IllegalArgumentException.class, () -> accounts.registerServer("Bad_ID", "Server"));
			assertThrows(IllegalArgumentException.class, () -> accounts.merge(user, UUID.randomUUID()));
		}
	}

	@Test
	void connectedServerProfilePictureIsStoredAndUpdated() throws Exception {
		Path database = temporaryDirectory.resolve("server-profile.sqlite");
		try (AccountService accounts = new AccountService(database)) {
			accounts.registerConnectedServer(
					"fabric-server", "Fabric Server", "https://example.com/fabric.png");
			assertEquals("https://example.com/fabric.png",
					accounts.serverProfilePictureUrl("fabric-server"));
			assertThrows(IllegalArgumentException.class,
					() -> accounts.registerConnectedServer("bad-server", "Bad Server", "javascript:alert(1)"));
			accounts.registerConnectedServer("fabric-server", "Fabric Server", null);
			assertNull(accounts.serverProfilePictureUrl("fabric-server"));
		}
		try (AccountService accounts = new AccountService(database)) {
			assertNull(accounts.serverProfilePictureUrl("fabric-server"));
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
		}
	}
}
