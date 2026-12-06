package eu.hexasis.baseline.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public final class ScreenshotShareScreen extends Screen {
	private static final int SHARE_BUTTON_WIDTH = 52;
	private static final int CANCEL_BUTTON_WIDTH = 52;
	private static final int BUTTON_SPACING = 4;
	private final Screen parent;
	private final Path screenshot;
	private final byte[] clipboardImage;
	private final String caption;
	private final Runnable onShared;
	private Identifier screenshotTexture;
	private int screenshotWidth;
	private int screenshotHeight;
	private boolean textureFailed;
	private boolean globalChannelSelected;

	public ScreenshotShareScreen(Screen parent, Path screenshot, String caption, Runnable onShared) {
		super(Component.literal("Share screenshot"));
		this.parent = parent;
		this.screenshot = screenshot;
		this.clipboardImage = null;
		this.caption = caption;
		this.onShared = onShared;
	}

	public ScreenshotShareScreen(Screen parent, byte[] clipboardImage, String caption, Runnable onShared) {
		super(Component.literal("Share image"));
		this.parent = parent;
		this.screenshot = null;
		this.clipboardImage = clipboardImage.clone();
		this.caption = caption;
		this.onShared = onShared;
	}

	@Override
	protected void init() {
		loadScreenshotTexture();
		int panelLeft = (width - panelWidth()) / 2;
		int buttonY = actionButtonsY();
		int buttonRight = panelLeft + panelWidth() - 12;
		int cancelButtonX = buttonRight - CANCEL_BUTTON_WIDTH;
		int shareButtonX = cancelButtonX - BUTTON_SPACING - SHARE_BUTTON_WIDTH;
		int checkboxX = shareButtonX - BUTTON_SPACING - globalCheckboxWidth();
		addRenderableWidget(Button.builder(Component.literal("Share"), button -> share())
				.bounds(shareButtonX, buttonY, SHARE_BUTTON_WIDTH, 20)
				.build());
		addRenderableWidget(Button.builder(Component.literal("Cancel"), button -> onClose())
				.bounds(cancelButtonX, buttonY, CANCEL_BUTTON_WIDTH, 20)
				.build());
		addRenderableWidget(Checkbox.builder(Component.literal("Global"), font)
				.pos(checkboxX, buttonY + 1)
				.selected(globalChannelSelected)
				.onValueChange((checkbox, selected) -> globalChannelSelected = selected)
				.build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int panelWidth = panelWidth();
		int panelLeft = (width - panelWidth) / 2;
		int panelTop = panelTop();
		int imageTop = panelTop + 12;
		if (screenshotTexture == null) {
			graphics.text(font, "Image preview unavailable", width / 2 - 75, imageTop + 4,
					0xFFFF7777, true);
		} else {
			int imageWidth = displayImageWidth();
			int imageHeight = displayImageHeight();
			int imageX = (width - imageWidth) / 2;
			graphics.fill(imageX - 1, imageTop - 1, imageX + imageWidth + 1, imageTop + imageHeight + 1,
					0xFF000000);
			graphics.blit(RenderPipelines.GUI_TEXTURED, screenshotTexture, imageX, imageTop, 0.0F, 0.0F,
					imageWidth, imageHeight, screenshotWidth, screenshotHeight, screenshotWidth, screenshotHeight,
					0xFFFFFFFF);
		}
		graphics.text(font, screenshotDetails(), panelLeft + 12, detailsY(), 0xFFFFFFFF, true);
		super.extractRenderState(graphics, mouseX, mouseY, delta);
	}

	@Override
	public void onClose() {
		if (clipboardImage == null) {
			BaselineFabricImageSharing.reportScreenshotCanceled();
		} else {
			BaselineFabricImageSharing.reportImageCanceled();
		}
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void removed() {
		if (screenshotTexture != null) {
			Minecraft.getInstance().getTextureManager().release(screenshotTexture);
			screenshotTexture = null;
		}
	}

	private void share() {
		boolean queued = clipboardImage == null
				? BaselineFabricImageSharing.shareScreenshot(screenshot, caption, globalChannelSelected)
				: BaselineFabricImageSharing.shareClipboardImage(clipboardImage, caption, globalChannelSelected);
		if (queued) {
			onShared.run();
			Minecraft.getInstance().gui.setScreen(parent);
		}
	}

	private void loadScreenshotTexture() {
		if (screenshotTexture != null || textureFailed) {
			return;
		}
		try (var input = clipboardImage == null
				? Files.newInputStream(screenshot) : new ByteArrayInputStream(clipboardImage)) {
			NativeImage image = NativeImage.read(input);
			screenshotWidth = image.getWidth();
			screenshotHeight = image.getHeight();
			screenshotTexture = Identifier.fromNamespaceAndPath(
					"baseline", "screenshot_share/" + UUID.randomUUID().toString().replace("-", ""));
			Minecraft.getInstance().getTextureManager().register(screenshotTexture,
					new DynamicTexture(() -> "Baseline screenshot share", image));
		} catch (IOException | RuntimeException exception) {
			textureFailed = true;
			System.getLogger(ScreenshotShareScreen.class.getName()).log(
					System.Logger.Level.WARNING, "Could not load screenshot preview.", exception);
		}
	}

	private float imageScale() {
		int maxWidth = Math.max(1, width - 48);
		int maxHeight = Math.max(1, height - 164);
		return Math.min(1.0F, Math.min((float) maxWidth / screenshotWidth,
				(float) maxHeight / screenshotHeight));
	}

	private int displayImageWidth() {
		return Math.max(1, Math.round(screenshotWidth * imageScale()));
	}

	private int displayImageHeight() {
		return Math.max(1, Math.round(screenshotHeight * imageScale()));
	}

	private int mediaSlotHeight() {
		return screenshotTexture == null ? 18 : displayImageHeight();
	}

	private int panelWidth() {
		int detailsWidth = font.width(screenshotDetails());
		int buttonsWidth = globalCheckboxWidth() + BUTTON_SPACING + SHARE_BUTTON_WIDTH
				+ BUTTON_SPACING + CANCEL_BUTTON_WIDTH;
		int contentWidth = Math.max(screenshotTexture == null ? 0 : displayImageWidth(),
				Math.max(detailsWidth, buttonsWidth));
		return Math.min(Math.max(1, width - 24), contentWidth + 24);
	}

	private int panelHeight() {
		return 12 + mediaSlotHeight() + 8 + 20 + 12;
	}

	private int panelTop() {
		return (height - panelHeight()) / 2;
	}

	private int detailsY() {
		return panelTop() + 12 + mediaSlotHeight() + 8;
	}

	private int actionButtonsY() {
		return detailsY() - (20 - font.lineHeight) / 2;
	}

	private int globalCheckboxWidth() {
		return font.width("Global") + 24;
	}

	private String screenshotDetails() {
		String dimensions = screenshotTexture == null ? "Preview unavailable"
				: screenshotWidth + " × " + screenshotHeight;
		String imageName = screenshot == null ? "clipboard.png" : screenshot.getFileName().toString();
		return imageName + " - " + dimensions;
	}
}