package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineUser;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class BaselineImageUploadAssembler {
	public static final int MAX_IN_PROGRESS_UPLOADS = 4;
	private static final long DEFAULT_TIMEOUT_NANOS = Duration.ofSeconds(30).toNanos();
	private final Map<UUID, UploadAssembly> uploadsByPlayer = new HashMap<>();
	private final int maxInProgressUploads;
	private final long timeoutNanos;

	public BaselineImageUploadAssembler() {
		this(MAX_IN_PROGRESS_UPLOADS, DEFAULT_TIMEOUT_NANOS);
	}

	BaselineImageUploadAssembler(int maxInProgressUploads, long timeoutNanos) {
		if (maxInProgressUploads < 1 || timeoutNanos < 1) {
			throw new IllegalArgumentException("Image upload assembler limits must be positive");
		}
		this.maxInProgressUploads = maxInProgressUploads;
		this.timeoutNanos = timeoutNanos;
	}

	public synchronized Optional<BaselineImageUpload> accept(
			UUID playerUuid, BaselineUser user, String channel, BaselineImageUploadChunk chunk) {
		Objects.requireNonNull(playerUuid, "playerUuid");
		Objects.requireNonNull(user, "user");
		Objects.requireNonNull(channel, "channel");
		Objects.requireNonNull(chunk, "chunk");
		if (!playerUuid.equals(user.minecraftUuid())) {
			throw new IllegalArgumentException("Image upload user does not match the connected player");
		}
		long now = System.nanoTime();
		removeExpired(now);
		UploadAssembly assembly = uploadsByPlayer.get(playerUuid);
		if (assembly == null) {
			if (chunk.chunkIndex() != 0) {
				throw new IllegalArgumentException("Image upload must start with its first chunk");
			}
			if (uploadsByPlayer.size() >= maxInProgressUploads) {
				throw new IllegalArgumentException("Too many image uploads are in progress");
			}
			assembly = new UploadAssembly(playerUuid, chunk, channel, now);
			uploadsByPlayer.put(playerUuid, assembly);
		}
		if (!assembly.matches(playerUuid, chunk, channel) || chunk.chunkIndex() != assembly.nextChunkIndex) {
			uploadsByPlayer.remove(playerUuid);
			throw new IllegalArgumentException("Image upload chunks are inconsistent or out of order");
		}
		assembly.append(chunk, now);
		if (assembly.nextChunkIndex != assembly.chunkCount) {
			return Optional.empty();
		}
		uploadsByPlayer.remove(playerUuid);
		if (assembly.bytes.size() != assembly.totalByteLength) {
			throw new IllegalArgumentException("Image upload is incomplete");
		}
		BaselineImageUploadMetadata metadata = new BaselineImageUploadMetadata(
				channel, user, assembly.fileName, assembly.contentType, assembly.caption, assembly.totalByteLength);
		return Optional.of(new BaselineImageUpload(metadata, assembly.bytes.toByteArray()));
	}

	public synchronized void removeForPlayer(UUID playerUuid) {
		uploadsByPlayer.remove(playerUuid);
	}

	public synchronized void clear() {
		uploadsByPlayer.clear();
	}

	public synchronized void cleanupExpired() {
		removeExpired(System.nanoTime());
	}

	synchronized int inProgressCount() {
		cleanupExpired();
		return uploadsByPlayer.size();
	}

	private void removeExpired(long now) {
		uploadsByPlayer.values().removeIf(assembly -> now - assembly.lastUpdatedNanos > timeoutNanos);
	}

	private static final class UploadAssembly {
		private final UUID playerUuid;
		private final UUID uploadId;
		private final int chunkCount;
		private final int totalByteLength;
		private final String fileName;
		private final String contentType;
		private final String caption;
		private final String channel;
		private final ByteArrayOutputStream bytes;
		private int nextChunkIndex;
		private long lastUpdatedNanos;

		private UploadAssembly(UUID playerUuid, BaselineImageUploadChunk firstChunk, String channel, long now) {
			this.playerUuid = playerUuid;
			this.uploadId = firstChunk.uploadId();
			this.chunkCount = firstChunk.chunkCount();
			this.totalByteLength = firstChunk.totalByteLength();
			this.fileName = firstChunk.fileName();
			this.contentType = firstChunk.contentType();
			this.caption = firstChunk.caption();
			this.channel = channel;
			this.bytes = new ByteArrayOutputStream(totalByteLength);
			this.lastUpdatedNanos = now;
		}

		private boolean matches(UUID player, BaselineImageUploadChunk chunk, String requestedChannel) {
			return playerUuid.equals(player) && uploadId.equals(chunk.uploadId())
					&& chunkCount == chunk.chunkCount() && totalByteLength == chunk.totalByteLength()
					&& fileName.equals(chunk.fileName()) && contentType.equals(chunk.contentType())
					&& Objects.equals(caption, chunk.caption()) && channel.equals(requestedChannel);
		}

		private void append(BaselineImageUploadChunk chunk, long now) {
			bytes.writeBytes(chunk.data());
			nextChunkIndex++;
			lastUpdatedNanos = now;
		}
	}
}