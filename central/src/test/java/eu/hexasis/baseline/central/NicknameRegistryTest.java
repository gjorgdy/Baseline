package eu.hexasis.baseline.central;

import eu.hexasis.baseline.client.nickname.NicknameRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class NicknameRegistryTest {
	private final UUID playerId = UUID.randomUUID();

	@AfterEach
	void clearRegistry() {
		NicknameRegistry.clear();
	}

	@Test
	void keepsOriginalUsernameDistinctFromNickname() {
		NicknameRegistry.setOriginalUsername(playerId, "OriginalPlayer");
		NicknameRegistry.setNickname(playerId, "Preferred Name");

		assertEquals("OriginalPlayer", NicknameRegistry.originalUsernameFor(playerId, "Preferred Name"));
		assertEquals("Preferred Name", NicknameRegistry.displayNameFor(playerId, "OriginalPlayer"));
	}
}
