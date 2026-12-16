package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WarningsTest {
	@Test
	@Tag("TestID=VCS-UT-DIA-001")
	void keepsActionableDiagnosticsWithoutWebhookCredentials() {
		Warnings warnings = new Warnings(null);
		warnings.warn("Webhook token=plain-secret https://discord.com/api/webhooks/123456789012345678/webhook-secret");

		DiscordDiagnostic diagnostic = warnings.recentDiagnostics().getFirst();
		assertTrue(diagnostic.message().contains("token=[redacted]"));
		assertTrue(diagnostic.message().contains("[Discord webhook URL redacted]"));
		assertFalse(diagnostic.message().contains("plain-secret"));
		assertFalse(diagnostic.message().contains("webhook-secret"));
	}
}