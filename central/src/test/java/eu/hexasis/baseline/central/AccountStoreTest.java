package eu.hexasis.baseline.central;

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

final class AccountStoreTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	void mergingKeepsOldestAccountAndCombinesLinksNicknameAndRoles() throws Exception {
		Path database = temporaryDirectory.resolve("accounts.sqlite");
		UUID firstMinecraftId = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID secondMinecraftId = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID survivor;

		try (AccountStore accounts = new AccountStore(database)) {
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
			assertTrue(accounts.hasMinecraftRole(firstMinecraftId, "fabric-server", "whitelist"));
			assertTrue(accounts.hasMinecraftRole(secondMinecraftId, "fabric-server", "chat"));
			assertFalse(accounts.hasMinecraftRole(firstMinecraftId, "another-server", "chat"));
			assertEquals("Oldest Nick", accounts.nicknameForMinecraft(firstMinecraftId, "Fallback"));
			assertEquals("Oldest Nick", accounts.nicknameForMinecraft(secondMinecraftId, "Fallback"));
			assertEquals(2, accounts.minecraftNicknames().size());
			assertEquals(1, accounts.list().size());
		}

		try (AccountStore accounts = new AccountStore(database)) {
			AccountStore.Account persisted = accounts.find(survivor);
			assertNotNull(persisted);
			assertEquals(3, persisted.links().size());
			assertEquals(2, persisted.roles().size());
			assertEquals("Oldest Nick", persisted.nickname());
		}
	}

	@Test
	void linkedExternalIdentityCannotBeClaimedByAnotherAccount() throws Exception {
		try (AccountStore accounts = new AccountStore(temporaryDirectory.resolve("links.sqlite"))) {
			UUID first = accounts.create(null);
			UUID second = accounts.create(null);
			String minecraftId = "00000000-0000-0000-0000-000000000003";
			accounts.link(first, "minecraft", minecraftId);

			assertThrows(IllegalArgumentException.class,
					() -> accounts.link(second, "minecraft", minecraftId));
		}
	}
}
