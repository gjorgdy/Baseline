package eu.hexasis.baseline.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import eu.hexasis.baseline.client.chat.ImagePreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Registers and draws animated emoji artwork for Fabric GUI elements. */
public final class EmojiTextureRenderer {
	private static final int MAX_TEXTURES = 64;
	private static final Map<String, List<Identifier>> TEXTURES = new LinkedHashMap<>(16, 0.75f, true);
	private static final Set<String> FAILED_TEXTURES = new HashSet<>();
	private static final System.Logger LOGGER = System.getLogger(EmojiTextureRenderer.class.getName());
	private static int textureCount;

	private EmojiTextureRenderer() {
	}

	/** Draws the current frame of an image preview at the requested GUI bounds. */
	public static void render(
			GuiGraphicsExtractor graphics, ImagePreview preview, int x, int y, int width, int height) {
		Minecraft minecraft = Minecraft.getInstance();
		List<Identifier> textures = textures(minecraft, preview);
		if (textures == null || textures.isEmpty()) {
			return;
		}
		int frame = preview.currentFrameIndex(System.currentTimeMillis());
		Identifier texture = textures.get(Math.min(frame, textures.size() - 1));
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture,
				x, y, 0.0F, 0.0F, width, height,
				preview.width(), preview.height(), preview.width(), preview.height(), 0xFFFFFFFF);
	}

	private static List<Identifier> textures(Minecraft minecraft, ImagePreview preview) {
		if (FAILED_TEXTURES.contains(preview.url())) {
			return null;
		}
		List<Identifier> textures = TEXTURES.get(preview.url());
		if (textures != null) {
			return textures;
		}

		List<Identifier> created = new ArrayList<>(preview.frameCount());
		String baseName = UUID.nameUUIDFromBytes(preview.url().getBytes(StandardCharsets.UTF_8))
				.toString().replace("-", "");
		try {
			for (int index = 0; index < preview.frameCount(); index++) {
				NativeImage image = NativeImage.read(new ByteArrayInputStream(preview.framePngBytes(index)));
				Identifier identifier = Identifier.fromNamespaceAndPath(
						"baseline", "emoji_artwork/" + baseName + "_" + index);
				minecraft.getTextureManager().register(identifier,
						new DynamicTexture(() -> "Baseline emoji artwork", image));
				created.add(identifier);
			}
			textures = List.copyOf(created);
			TEXTURES.put(preview.url(), textures);
			textureCount += textures.size();
			while (textureCount > MAX_TEXTURES && !TEXTURES.isEmpty()) {
				String oldestUrl = TEXTURES.keySet().iterator().next();
				List<Identifier> oldestTextures = TEXTURES.remove(oldestUrl);
				textureCount -= oldestTextures.size();
				oldestTextures.forEach(minecraft.getTextureManager()::release);
			}
			return textures;
		} catch (IOException | RuntimeException exception) {
			created.forEach(minecraft.getTextureManager()::release);
			FAILED_TEXTURES.add(preview.url());
			LOGGER.log(System.Logger.Level.WARNING, "Could not decode an emoji artwork image.", exception);
			return null;
		}
	}
}