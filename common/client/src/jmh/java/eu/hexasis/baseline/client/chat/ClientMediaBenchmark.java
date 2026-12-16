package eu.hexasis.baseline.client.chat;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

@State(Scope.Thread)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
public class ClientMediaBenchmark {
	private List<String> recentMessages;
	private List<String> additionalUrls;
	private byte[] pngBytes;

	@Setup(Level.Trial)
	public void prepareInputs() throws IOException {
		recentMessages = List.of(
				"[Survival] <Alex> Check https://example.com/guide and https://media.tenor.com/abc123/tenor.gif",
				"[Creative] <Sam> Build showcase https://example.com/gallery",
				"[Survival] <Alex> https://media.giphy.com/media/abc123/giphy.mp4");
		additionalUrls = List.of("https://example.com/open-graph.png");
		BufferedImage image = new BufferedImage(640, 360, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				image.setRGB(x, y, 0xFF000000 | (x * 255 / image.getWidth()) << 16 | (y * 255 / image.getHeight()) << 8);
			}
		}
		try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			ImageIO.write(image, "png", output);
			pngBytes = output.toByteArray();
		}
	}

	@Benchmark
	public int prepareChatMediaPreviews() {
		int linkCount = recentMessages.stream().mapToInt(message -> LinkParser.findLinks(message).size()).sum();
		return linkCount + ImagePreviews.countSlots(recentMessages, additionalUrls);
	}

	@Benchmark
	public long decodePngPreview() throws IOException {
		ImageData image = ImageCache.decodeImage(pngBytes);
		return (long) image.width() * image.height() + image.frameCount();
	}
}