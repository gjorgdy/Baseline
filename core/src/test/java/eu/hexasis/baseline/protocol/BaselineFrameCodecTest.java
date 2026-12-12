package eu.hexasis.baseline.protocol;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineFrameCodecTest {
	@Test
	@Tag("TestID=VCS-UT-PRO-001")
	void roundTripsTheSharedJsonEnvelope() {
		String encoded = BaselineProtocol.frame("QUIT", Map.of());
		var envelope = JsonParser.parseString(encoded).getAsJsonObject();

		assertEquals(BaselineProtocol.VERSION, envelope.get("version").getAsInt());
		assertTrue(envelope.get("timestamp").isJsonPrimitive());
		assertEquals("QUIT", BaselineProtocol.parseFrame(encoded).type());
	}
}