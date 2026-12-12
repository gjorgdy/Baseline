package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineSnapshotChunkAssemblerTest {
	@Test
	@Tag("TestID=VCS-UT-SNP-001")
	void assemblesOutOfOrderChunksInIndexOrder() {
		BaselineSnapshotChunkAssembler<String> assembler = new BaselineSnapshotChunkAssembler<>(10, 40, false);

		assertNull(assembler.accept("snapshot", 1, 2, List.of("second")));
		assertEquals(List.of("first", "second"), assembler.accept("snapshot", 0, 2, List.of("first")));
	}

	@Test
	@Tag("TestID=VCS-UT-SNP-002")
	void preservesDirectionSpecificDuplicateChunkRules() {
		BaselineSnapshotChunkAssembler<String> strict = new BaselineSnapshotChunkAssembler<>(10, 40, false);
		BaselineSnapshotChunkAssembler<String> idempotent = new BaselineSnapshotChunkAssembler<>(10, 40, true);

		strict.accept("snapshot", 0, 2, List.of("first"));
		assertThrows(IllegalArgumentException.class,
				() -> strict.accept("snapshot", 0, 2, List.of("first")));
		idempotent.accept("snapshot", 0, 2, List.of("first"));
		assertNull(idempotent.accept("snapshot", 0, 2, List.of("first")));
	}
}