package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineDiscordEmojiProtocolTest {
	@Test
	@Tag("TestID=VCS-UT-GDE-001")
	void encodesAndReassemblesBoundedGuildEmojiSnapshotChunks() {
		List<BaselineDiscordEmoji> emojis = IntStream.range(0, 65)
				.mapToObj(index -> new BaselineDiscordEmoji("emoji_" + index,
						Long.toString(123456789012345678L + index), index % 2 == 0))
				.toList();
		List<String> frames = BaselineProtocol.encodeDiscordEmojiSnapshot(emojis);
		BaselineSnapshotChunkAssembler<BaselineDiscordEmoji> assembler = new BaselineSnapshotChunkAssembler<>(
				BaselineProtocol.MAX_DISCORD_EMOJI_CHUNKS,
				BaselineProtocol.DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE, false);

		assertEquals(2, frames.size());
		assertTrue(frames.stream().allMatch(frame -> frame.length() <= BaselineProtocol.MAX_FRAME_LENGTH));
		var second = BaselineProtocol.decodeDiscordEmojiSnapshotChunk(BaselineProtocol.parseFrame(frames.get(1)));
		var first = BaselineProtocol.decodeDiscordEmojiSnapshotChunk(BaselineProtocol.parseFrame(frames.get(0)));
		assertNull(assembler.accept(second.snapshotId(), second.chunkIndex(), second.chunkCount(), second.emojis()));
		assertEquals(emojis, assembler.accept(first.snapshotId(), first.chunkIndex(), first.chunkCount(), first.emojis()));
	}

	@Test
	@Tag("TestID=VCS-UT-GDE-002")
	void encodesAnEmptySnapshotAndRejectsMalformedEmojiFields() {
		List<String> frames = BaselineProtocol.encodeDiscordEmojiSnapshot(List.of());
		var emptyChunk = BaselineProtocol.decodeDiscordEmojiSnapshotChunk(BaselineProtocol.parseFrame(frames.getFirst()));
		assertEquals(List.of(), emptyChunk.emojis());
		assertNotNull(emptyChunk.snapshotId());

		String malformedFrame = BaselineProtocol.frame("DISCORD_EMOJI_SNAPSHOT", Map.of(
				"snapshot_id", "snapshot", "chunk_index", 0, "chunk_count", 1,
				"emojis", List.of(Map.of("name", "wave", "id", "123456789012345678", "animated", "false"))));
		assertThrows(IllegalArgumentException.class, () -> BaselineProtocol.decodeDiscordEmojiSnapshotChunk(
				BaselineProtocol.parseFrame(malformedFrame)));
		List<BaselineDiscordEmoji> oversizedSnapshot = IntStream.range(0, BaselineProtocol.MAX_DISCORD_EMOJI_COUNT + 1)
				.mapToObj(index -> new BaselineDiscordEmoji("emoji_" + index,
						Long.toString(123456789012345678L + index), false))
				.toList();
		assertThrows(IllegalArgumentException.class,
				() -> BaselineProtocol.encodeDiscordEmojiSnapshot(oversizedSnapshot));
	}
}