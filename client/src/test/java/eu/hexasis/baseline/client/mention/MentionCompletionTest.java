package eu.hexasis.baseline.client.mention;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class MentionCompletionTest {
	private static final BaselineUser ALEX = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex", Map.of("discord", "123456789012345678"));
	private static final BaselineUser ALEX_SMITH = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000002"), "Alex Smith", Map.of("discord", "123456789012345679"));
	private static final BaselineUser UNLINKED = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000003"), "Alfred", Map.of("minecraft", "00000000-0000-0000-0000-000000000003"));

	@AfterEach
	void clearMentionDirectory() {
		MentionDirectory.clear();
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-004")
	void suggestsLinkedAccountsFromTheActiveAtPrefix() {
		MentionDirectory.replace(List.of(ALEX, ALEX_SMITH, UNLINKED));

		assertEquals(List.of(ALEX, ALEX_SMITH), MentionCompletion.suggestions("hello @Alex", 11));
		assertEquals(List.of(ALEX_SMITH), MentionCompletion.suggestions("@Alex S", 7));
		assertEquals(List.of(), MentionCompletion.suggestions("mail@Alex", 9));
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-005")
	void completesSelectedAccountAndPreservesTextAfterTheCursor() {
		String completed = MentionCompletion.complete("hey @Al and rest", 7, ALEX_SMITH);

		assertEquals("hey @Alex Smith and rest", completed);
		assertEquals(15, MentionCompletion.cursorAfterCompletion("hey @Al and rest", 7, ALEX_SMITH));
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-009")
	void cyclesThroughSuggestionsAndWrapsAtBothEnds() {
		MentionDirectory.replace(List.of(ALEX, ALEX_SMITH));
		MentionSelection selection = new MentionSelection();
		selection.update("@A", 2);

		selection.move(-1);
		assertEquals(ALEX_SMITH, selection.selected());
		selection.move(1);
		assertEquals(ALEX, selection.selected());
		selection.update("ordinary chat", 13);
		selection.update("@A", 2);
		assertEquals(ALEX, selection.selected());
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-010")
	void appliesMentionDirectoryOnlyAfterEverySnapshotChunkArrives() {
		MentionDirectory.replace(List.of(ALEX));
		String snapshotId = "00000000-0000-0000-0000-000000000010";

		MentionDirectory.acceptSnapshotChunk(snapshotChunk(snapshotId, 1, 2, ALEX_SMITH));
		assertEquals(List.of(ALEX), MentionDirectory.users());
		MentionDirectory.acceptSnapshotChunk(snapshotChunk(snapshotId, 0, 2, ALEX));

		assertEquals(List.of(ALEX, ALEX_SMITH), MentionDirectory.users());
		assertEquals(2, MentionDirectory.snapshotFrames().size());
	}

	private static JsonObject snapshotChunk(String snapshotId, int chunkIndex, int chunkCount, BaselineUser user) {
		JsonArray users = new JsonArray();
		users.add(BaselineProtocol.encodeUser(user));
		JsonObject data = new JsonObject();
		data.addProperty("snapshot_id", snapshotId);
		data.addProperty("chunk_index", chunkIndex);
		data.addProperty("chunk_count", chunkCount);
		data.add("users", users);
		return data;
	}
}