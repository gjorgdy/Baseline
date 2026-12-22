package eu.hexasis.baseline.protocol;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineFrameCodecTest {
	@Test
	@Tag("TestID=VCS-UT-PRO-001")
	void roundTripsTheSharedJsonEnvelope() {
		String encoded = BaselineProtocol.frame("QUIT", Map.of());
		var envelope = JsonParser.parseString(encoded).getAsJsonObject();

		assertEquals(BaselineProtocol.VERSION, envelope.get("version").getAsInt());
		assertFalse(envelope.has("timestamp"));
		assertEquals("QUIT", BaselineProtocol.parseFrame(encoded).type());
	}

	@Test
	@Tag("TestID=VCS-UT-PRO-002")
	void reportsExpectedAndReceivedProtocolVersions() {
		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.parseFrame("""
						{"version":8,"type":"WELCOME","data":{}}
						"""));

		assertEquals("Unsupported or missing protocol version (expected "
				+ BaselineProtocol.VERSION + ", received 8)", failure.getMessage());
	}
}