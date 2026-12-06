package eu.hexasis.baseline.client.connection;

import eu.hexasis.baseline.client.config.ClientConfig;
import eu.hexasis.baseline.client.image.ImageUploadChunker;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ConnectionImageUploadTest {
	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final ClientConfig CONFIG = new ClientConfig(
			URI.create("ws://127.0.0.1:25579/baseline"), "survival", "Survival", null,
			"S", "#123456", "#55FF55", "#FFAA00", "#FF5555", "#AA55FF", null, false);
	private static final Logger LOGGER = new Logger() {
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
	@Tag("TestID=VCS-UT-IMG-020")
	void routesUploadsToTheSelectedChannel() {
		BaselineImageUpload globalUpload = upload(true);
		BaselineImageUpload serverUpload = upload(false);

		assertEquals("baseline/global", globalUpload.metadata().channel());
		assertEquals("baseline/survival", serverUpload.metadata().channel());
	}

	private static BaselineImageUpload upload(boolean globalChannel) {
		Connection connection = new Connection(CONFIG, LOGGER, ignored -> { });
		byte[] imageBytes = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
		var chunk = ImageUploadChunker.split("image.png", "image/png", null, imageBytes).getFirst();
		return connection.acceptImageUploadChunk(PLAYER_ID, "Alex", chunk, globalChannel).orElseThrow();
	}
}