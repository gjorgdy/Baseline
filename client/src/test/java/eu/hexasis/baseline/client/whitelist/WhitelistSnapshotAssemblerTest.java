package eu.hexasis.baseline.client.whitelist;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class WhitelistSnapshotAssemblerTest {
	@Test
	@Tag("TestID=VCS-UT-WLS-003")
	void assemblesOutOfOrderChunksIntoOneCompleteSnapshot() {
		WhitelistSnapshotAssembler assembler = new WhitelistSnapshotAssembler();
		UUID first = UUID.fromString("00000000-0000-0000-0000-000000000941");
		UUID second = UUID.fromString("00000000-0000-0000-0000-000000000942");

		assertNull(assembler.accept("snapshot-1", 1, 2, List.of(second)));
		Set<UUID> snapshot = assembler.accept("snapshot-1", 0, 2, List.of(first));

		assertEquals(Set.of(first, second), snapshot);
	}
}