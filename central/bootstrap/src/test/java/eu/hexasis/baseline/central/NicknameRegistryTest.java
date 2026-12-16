package eu.hexasis.baseline.central;

import eu.hexasis.baseline.client.nickname.Registry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class NicknameRegistryTest {
	private final UUID playerId = UUID.randomUUID();

	@AfterEach
	void clearRegistry() {
		Registry.clear();
	}

	@Test
	void keepsOriginalUsernameDistinctFromNickname() {
		Registry.setOriginalUsername(playerId, "OriginalPlayer");
		Registry.setNickname(playerId, "Preferred Name");

		assertEquals("OriginalPlayer", Registry.originalUsernameFor(playerId, "Preferred Name"));
		assertEquals("Preferred Name", Registry.displayNameFor(playerId, "OriginalPlayer"));
	}
}
