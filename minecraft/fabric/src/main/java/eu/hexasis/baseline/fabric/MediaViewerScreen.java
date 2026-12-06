package eu.hexasis.baseline.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import eu.hexasis.baseline.client.chat.ChatImagePreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MediaViewerScreen extends Screen {
	private static final System.Logger LOGGER = System.getLogger(MediaViewerScreen.class.getName());
	private static final int CLOSE_BUTTON_WIDTH = 52;
	private static final int OPEN_URL_BUTTON_WIDTH = 68;
	private static final int BUTTON_SPACING = 4;
	private final Screen parent;
	private final ChatImagePreview preview;
	private final List<Identifier> frameTextures = new ArrayList<>();
	private Button playbackButton;
	private long animationStartedAtMillis;
	private long pausedAtMillis;
	private boolean paused;
	private boolean textureFailed;

	public MediaViewerScreen(Screen parent, ChatImagePreview preview) {
		super(Component.empty());
		this.parent = parent;
		this.preview = preview;
		animationStartedAtMillis = System.currentTimeMillis();
	}

	@Override
	protected void init() {
		loadTextures();
		int detailsY = detailsY();
		int panelLeft = (width - panelWidth()) / 2;
		Button openUrlButton = addRenderableWidget(Button.builder(Component.literal("Open URL"), button ->
				ConfirmLinkScreen.confirmLinkNow(this, URI.create(preview.url()), false))
				.bounds(panelLeft + panelWidth() - 12 - CLOSE_BUTTON_WIDTH - BUTTON_SPACING - OPEN_URL_BUTTON_WIDTH,
						detailsY - 5, OPEN_URL_BUTTON_WIDTH, 20)
				.build());
		openUrlButton.active = !"baseline-local-image".equals(URI.create(preview.url()).getScheme());
		addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose())
				.bounds(panelLeft + panelWidth() - 12 - CLOSE_BUTTON_WIDTH, detailsY - 5,
						CLOSE_BUTTON_WIDTH, 20)
				.build());
		if (preview.frameCount() > 1) {
			playbackButton = addRenderableWidget(Button.builder(Component.literal("Pause"), button -> togglePlayback())
					.bounds(width / 2 - 44, detailsY + rowHeight() + 6, 88, 20)
					.build());
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int panelWidth = panelWidth();
		int panelLeft = (width - panelWidth) / 2;
		int panelTop = panelTop();

		int imageTop = panelTop + 12;
		if (textureFailed) {
			graphics.text(font, "Media could not be displayed", width / 2 - 81, imageTop + 4,
					0xFFFF7777, true);
		} else if (!frameTextures.isEmpty()) {
			int frame = preview.frameCount() == 1 ? 0 : currentFrameIndex();
			int imageWidth = displayImageWidth();
			int imageHeight = displayImageHeight();
			int imageX = (width - imageWidth) / 2;
			graphics.fill(imageX - 1, imageTop - 1, imageX + imageWidth + 1, imageTop + imageHeight + 1,
					0xFF000000);
			graphics.blit(RenderPipelines.GUI_TEXTURED, frameTextures.get(frame), imageX, imageTop, 0.0F, 0.0F,
					imageWidth, imageHeight, preview.sourceWidth(), preview.sourceHeight(),
					preview.sourceWidth(), preview.sourceHeight(),
					0xFFFFFFFF);
		}

		graphics.text(font, mediaDetails(), panelLeft + 12, detailsY(), 0xFFFFFFFF, true);
		super.extractRenderState(graphics, mouseX, mouseY, delta);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void removed() {
		releaseTextures();
	}

	private void loadTextures() {
		if (!frameTextures.isEmpty() || textureFailed) {
			return;
		}
		String baseName = UUID.nameUUIDFromBytes(preview.url().getBytes(StandardCharsets.UTF_8))
				.toString().replace("-", "");
		try {
			for (int index = 0; index < preview.frameCount(); index++) {
				NativeImage image = NativeImage.read(new ByteArrayInputStream(preview.sourceFramePngBytes(index)));
				Identifier identifier = Identifier.fromNamespaceAndPath(
						"baseline", "media_viewer/" + baseName + "_" + index);
				Minecraft.getInstance().getTextureManager().register(identifier,
						new DynamicTexture(() -> "Baseline media viewer", image));
				frameTextures.add(identifier);
			}
		} catch (IOException exception) {
			textureFailed = true;
			releaseTextures();
			LOGGER.log(System.Logger.Level.WARNING, "Could not decode media for the viewer.", exception);
		}
	}

	private void releaseTextures() {
		for (Identifier identifier : frameTextures) {
			Minecraft.getInstance().getTextureManager().release(identifier);
		}
		frameTextures.clear();
	}

	private int currentFrameIndex() {
		long elapsed = (paused ? pausedAtMillis : System.currentTimeMillis()) - animationStartedAtMillis;
		return preview.currentFrameIndex(elapsed);
	}

	private float imageScale() {
		int maxWidth = Math.max(1, width - 48);
		int maxHeight = Math.max(1, height - 112);
		return Math.min(1.0F, Math.min((float) maxWidth / preview.sourceWidth(),
				(float) maxHeight / preview.sourceHeight()));
	}

	private int displayImageWidth() {
		return Math.max(1, Math.round(preview.sourceWidth() * imageScale()));
	}

	private int displayImageHeight() {
		return Math.max(1, Math.round(preview.sourceHeight() * imageScale()));
	}

	private int mediaSlotHeight() {
		return textureFailed || frameTextures.isEmpty() ? 18 : displayImageHeight();
	}

	private int panelWidth() {
		int detailsWidth = font.width(mediaDetails()) + 12 + OPEN_URL_BUTTON_WIDTH
				+ BUTTON_SPACING + CLOSE_BUTTON_WIDTH;
		int playbackWidth = preview.frameCount() > 1 ? 88 : 0;
		int contentWidth = Math.max(displayImageWidth(), Math.max(detailsWidth, playbackWidth));
		return Math.min(Math.max(1, width - 24), contentWidth + 24);
	}

	private int panelHeight() {
		return 12 + mediaSlotHeight() + 8 + rowHeight() + (preview.frameCount() > 1 ? 6 + 20 : 0) + 12;
	}

	private int panelTop() {
		return (height - panelHeight()) / 2;
	}

	private int detailsY() {
		return panelTop() + 12 + mediaSlotHeight() + 8;
	}

	private int rowHeight() {
		return Math.max(font.lineHeight, 20);
	}

	private String mediaDetails() {
		return preview.fileName() + " - " + preview.sourceWidth() + " × " + preview.sourceHeight();
	}

	private void togglePlayback() {
		long now = System.currentTimeMillis();
		if (paused) {
			animationStartedAtMillis += now - pausedAtMillis;
			paused = false;
		} else {
			pausedAtMillis = now;
			paused = true;
		}
		playbackButton.setMessage(Component.literal(paused ? "Resume" : "Pause"));
	}

}