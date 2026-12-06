package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.client.image.ImageUploadProcessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.file.Path;

public final class BaselineNeoForgeImageSharing {
	private BaselineNeoForgeImageSharing() {
	}

	public static boolean shareScreenshot(Path screenshot, String caption, boolean globalChannel) {
		if (Minecraft.getInstance().getConnection() == null) {
			showMessage("Your screenshot could not be shared: you are not connected to a server.");
			return false;
		}
		boolean queued = ImageUploadProcessor.submitScreenshot(
				screenshot, caption,
				chunk -> PacketDistributor.sendToServer(new ImageUploadChunkPayload(chunk, globalChannel)),
				failure -> showMessage("Your screenshot could not be shared: " + failure.getMessage()));
		if (!queued) {
			showMessage("Your screenshot could not be shared: the image upload queue is full.");
		}
		return queued;
	}

	public static void openClipboardImageShare(Screen parent, String caption, Runnable onShared) {
		byte[] imageBytes;
		try {
			imageBytes = ImageUploadProcessor.captureClipboardImage();
		} catch (IOException exception) {
			showMessage("Your clipboard image could not be opened: " + exception.getMessage());
			return;
		}
		Minecraft.getInstance().setScreen(new ScreenshotShareScreen(parent, imageBytes, caption, onShared));
	}

	public static boolean shareClipboardImage(byte[] imageBytes, String caption, boolean globalChannel) {
		if (Minecraft.getInstance().getConnection() == null) {
			showMessage("Your clipboard image could not be shared: you are not connected to a server.");
			return false;
		}
		boolean queued = ImageUploadProcessor.submitClipboardImage(
				imageBytes, caption,
				chunk -> PacketDistributor.sendToServer(new ImageUploadChunkPayload(chunk, globalChannel)),
				failure -> showMessage("Your clipboard image could not be shared: " + failure.getMessage()));
		if (!queued) {
			showMessage("Your clipboard image could not be shared: the image upload queue is full.");
		}
		return queued;
	}

	public static void reportScreenshotCanceled() {
		showMessage("Screenshot sharing canceled.");
	}

	public static void reportImageCanceled() {
		showMessage("Image sharing canceled.");
	}

	private static void showMessage(String message) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.execute(() -> minecraft.gui.getChat().addMessage(Component.literal(message)));
	}
}