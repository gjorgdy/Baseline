package eu.hexasis.baseline.client.whitelist;

import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class SnapshotAssemblerTest {
	@Test
	@Tag("TestID=VCS-UT-WLS-008")
	void assemblesOutOfOrderChunksIntoOneCompleteSnapshot() {
		SnapshotAssembler assembler = new SnapshotAssembler();
		UUID first = UUID.fromString("00000000-0000-0000-0000-000000000941");
		UUID second = UUID.fromString("00000000-0000-0000-0000-000000000942");
		BaselinePlayerProfile firstProfile = new BaselinePlayerProfile(first, "First", "#AABBCC");
		BaselinePlayerProfile secondProfile = new BaselinePlayerProfile(second, "Second", "#DDEEFF");

		assertNull(assembler.accept("snapshot-1", 1, 2, List.of(secondProfile)));
		List<BaselinePlayerProfile> snapshot = assembler.accept("snapshot-1", 0, 2, List.of(firstProfile));

		assertEquals(List.of(firstProfile, secondProfile), snapshot);
	}
}