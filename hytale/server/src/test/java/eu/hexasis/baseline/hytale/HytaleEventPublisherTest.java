package eu.hexasis.baseline.hytale;

import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.nickname.Registry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class HytaleEventPublisherTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final Logger TEST_LOGGER = new Logger() {
		@Override
		public void info(String message) {
		}

		@Override
		public void warn(String message) {
		}

		@Override
		public void warn(String message, Throwable error) {
		}
	};

	@Test
	@Tag("TestID=VCS-UT-HYT-012")
	void publishesJoinAndLeaveEventsWithoutUsingTextAsAnImageUrl() {
		RelayConnection connection = new RelayConnection(config(), TEST_LOGGER, ignored -> { });

		assertEquals(RelayConnection.SendResult.NOT_CONNECTED,
				HytaleEventPublisher.sendPlayerJoined(connection, 0x55FF55, PLAYER_ID, "Alex"));
		assertEquals(RelayConnection.SendResult.NOT_CONNECTED,
				HytaleEventPublisher.sendPlayerLeft(connection, 0xFF5555, PLAYER_ID, "Alex"));
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-013")
	void usesBaselineNicknameForJoinMessageAndFallsBackToHytaleUsername() {
		try {
			Registry.setNickname(PLAYER_ID, "BaselineAlex");

			assertEquals("BaselineAlex joined the server",
					HytaleEventPublisher.playerJoinedMessage(PLAYER_ID, "HytaleAlex"));

			Registry.remove(PLAYER_ID);
			assertEquals("HytaleAlex joined the server",
					HytaleEventPublisher.playerJoinedMessage(PLAYER_ID, "HytaleAlex"));
		} finally {
			Registry.remove(PLAYER_ID);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-019")
	void usesBaselineNicknameForLeaveMessageAndFallsBackToHytaleUsername() {
		RelayConnection connection = new RelayConnection(config(), TEST_LOGGER, ignored -> { });
		try {
			Registry.setNickname(PLAYER_ID, "BaselineAlex");

			assertEquals("BaselineAlex left the server",
					HytaleEventPublisher.playerLeftMessage(PLAYER_ID, "HytaleAlex"));
			assertEquals(RelayConnection.SendResult.NOT_CONNECTED,
					HytaleEventPublisher.sendPlayerLeft(
							connection, 0xFF5555, PLAYER_ID, "HytaleAlex"));

			Registry.remove(PLAYER_ID);
			assertEquals("HytaleAlex left the server",
					HytaleEventPublisher.playerLeftMessage(PLAYER_ID, "HytaleAlex"));
		} finally {
			Registry.remove(PLAYER_ID);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-017")
	void publishesPlayerDeathWithNativeMessageAndNicknameFallback() {
		RelayConnection connection = new RelayConnection(config(), TEST_LOGGER, ignored -> { });
		try {
			Registry.setNickname(PLAYER_ID, "BaselineAlex");
			assertEquals("BaselineAlex died",
					HytaleEventPublisher.playerDiedMessage(PLAYER_ID, "HytaleAlex", null));
			assertEquals("HytaleAlex was slain by a Cave Golem",
					HytaleEventPublisher.playerDiedMessage(
							PLAYER_ID, "HytaleAlex", "HytaleAlex was slain by a Cave Golem"));
			assertEquals(RelayConnection.SendResult.NOT_CONNECTED,
					HytaleEventPublisher.sendPlayerDied(
							connection, 0xAA0000, PLAYER_ID, "HytaleAlex", null));

			Registry.remove(PLAYER_ID);
			assertEquals("HytaleAlex died",
					HytaleEventPublisher.playerDiedMessage(PLAYER_ID, "HytaleAlex", null));
		} finally {
			Registry.remove(PLAYER_ID);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-023")
	void translatesSecondPersonDeathMessageToNicknameAndThirdPersonGrammar() {
		try {
			Registry.setNickname(PLAYER_ID, "BaselineAlex");

			assertEquals("BaselineAlex fell to their death!",
					HytaleEventPublisher.playerDiedMessage(
							PLAYER_ID, "HytaleAlex", "You fell to your death!"));
			assertEquals("BaselineAlex was killed by Outlander Sorcerer!",
					HytaleEventPublisher.playerDiedMessage(
							PLAYER_ID, "HytaleAlex", "You were killed by Outlander Sorcerer!"));
			assertEquals("BaselineAlex is unable to save themselves and BaselineAlex has no lives left.",
					HytaleEventPublisher.playerDiedMessage(PLAYER_ID, "HytaleAlex",
							"You're unable to save yourself and you've no lives left."));
			assertEquals("Their weapon broke, but BaselineAlex does not survive.",
					HytaleEventPublisher.playerDiedMessage(
							PLAYER_ID, "HytaleAlex", "Your weapon broke, but you do not survive."));
			assertEquals("BaselineAlex can have their sword, and BaselineAlex does not need to die.",
					HytaleEventPublisher.playerDiedMessage(PLAYER_ID, "HytaleAlex",
							"You can have your sword, and you do not need to die."));
		} finally {
			Registry.remove(PLAYER_ID);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-018")
	void publishesDimensionChangeWithBaselineNicknameAndUsernameFallback() {
		RelayConnection connection = new RelayConnection(config(), TEST_LOGGER, ignored -> { });
		try {
			Registry.setNickname(PLAYER_ID, "BaselineAlex");
			assertEquals("BaselineAlex changed dimension to Forgotten Temple",
					HytaleEventPublisher.dimensionChangedMessage(PLAYER_ID, "HytaleAlex", "Forgotten Temple"));
			assertEquals(RelayConnection.SendResult.NOT_CONNECTED,
					HytaleEventPublisher.sendDimensionChanged(
							connection, PLAYER_ID, "HytaleAlex", "Forgotten Temple"));

			Registry.remove(PLAYER_ID);
			assertEquals("HytaleAlex changed dimension to Forgotten Temple",
					HytaleEventPublisher.dimensionChangedMessage(PLAYER_ID, "HytaleAlex", "Forgotten Temple"));
		} finally {
			Registry.remove(PLAYER_ID);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-020")
	void usesDimensionChangeMessageForWorldTransfersAndJoinMessageForInitialEntry() {
		try {
			Registry.setNickname(PLAYER_ID, "BaselineAlex");

			assertEquals("BaselineAlex changed dimension to Orbis",
					HytaleEventPublisher.worldEntryMessage(true, PLAYER_ID, "HytaleAlex", "Orbis"));
			assertEquals("BaselineAlex joined the server",
					HytaleEventPublisher.worldEntryMessage(false, PLAYER_ID, "HytaleAlex", "Orbis"));
			assertEquals(0xADFF2F, HytaleEventPublisher.DIMENSION_CHANGED_COLOR);
		} finally {
			Registry.remove(PLAYER_ID);
		}
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-022")
	void createsHytaleHeadshotUrlFromPlayerUuid() {
		assertEquals("https://api.hytl.skin/headshot/" + PLAYER_ID,
				HytaleEventPublisher.playerAvatarUrl(PLAYER_ID));
	}

	private static Config config() {
		return new Config(URI.create("ws://127.0.0.1:25579/baseline"),
				"survival", "Survival", null, "Baseline", "#55FFFF", "#55FF55", "#FFAA00",
				"#FF5555", "#AA55FF", null, false);
	}
}