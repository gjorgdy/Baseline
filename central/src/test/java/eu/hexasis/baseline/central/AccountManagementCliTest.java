package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AccountManagementCliTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-STA-002")
	void statsCommandPrintsConciseFourCountSummary() throws Exception {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		PrintStream originalOutput = System.out;
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("cli-stats.sqlite"));
				PrintStream capturedOutput = new PrintStream(output, true, StandardCharsets.UTF_8)) {
			System.setOut(capturedOutput);
			AccountManagementCli.run(accounts, new String[] {"stats"});
		} finally {
			System.setOut(originalOutput);
		}

		assertEquals(String.join(System.lineSeparator(),
				"Baseline integration statistics",
				"  Linked accounts: 0",
				"  Linked channels: 0",
				"  Linked roles: 0",
				"  Parent roles: 0",
				""), output.toString(StandardCharsets.UTF_8));
	}

	@Test
	@Tag("TestID=VCS-UT-AUT-001")
	void serverRegistrationPrintsTokenThatAuthenticatesTheServer() throws Exception {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		PrintStream originalOutput = System.out;
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("cli-server.sqlite"));
				PrintStream capturedOutput = new PrintStream(output, true, StandardCharsets.UTF_8)) {
			System.setOut(capturedOutput);
			try {
				AccountManagementCli.run(accounts, new String[] {
						"server", "register", "survival", "Survival", "Server"});
			} finally {
				System.setOut(originalOutput);
			}

			String[] outputLines = output.toString(StandardCharsets.UTF_8).split(System.lineSeparator());
			assertEquals("Registered server survival (Survival Server)", outputLines[0]);
			assertTrue(outputLines[1].startsWith(
					"Server token (save this in the Minecraft server config): "));
			String token = outputLines[1].substring(outputLines[1].indexOf(": ") + 2);
			assertEquals(43, token.length());
			assertEquals("survival", accounts.authenticateServer(token));
		}
	}
}