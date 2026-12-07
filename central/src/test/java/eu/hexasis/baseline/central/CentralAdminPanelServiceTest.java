package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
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
}