package eu.hexasis.baseline.fabric;

import eu.hexasis.baseline.client.image.ImageUploadProcessor;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;

public final class BaselineFabricImageSharing {
	private BaselineFabricImageSharing() {
	}

	public static boolean shareScreenshot(Path screenshot, String caption, boolean globalChannel) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!canSendImage(minecraft)) {
			showMessage("Your screenshot could not be shared: the connected server does not support image uploads.");
			return false;
		}
		boolean queued = ImageUploadProcessor.submitScreenshot(
				screenshot, caption,
				chunk -> ClientPlayNetworking.send(new ImageUploadChunkPayload(chunk, globalChannel)),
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
		Minecraft.getInstance().gui.setScreen(new ScreenshotShareScreen(parent, imageBytes, caption, onShared));
	}

	public static boolean shareClipboardImage(byte[] imageBytes, String caption, boolean globalChannel) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!canSendImage(minecraft)) {
			showMessage("Your clipboard image could not be shared: the connected server does not support image uploads.");
			return false;
		}
		boolean queued = ImageUploadProcessor.submitClipboardImage(
				imageBytes, caption,
				chunk -> ClientPlayNetworking.send(new ImageUploadChunkPayload(chunk, globalChannel)),
				failure -> showMessage("Your clipboard image could not be shared: " + failure.getMessage()));
		if (!queued) {
			showMessage("Your clipboard image could not be shared: the image upload queue is full.");
		}
		return queued;
	}

	public static boolean canSendImage(Minecraft minecraft) {
		return minecraft.getConnection() != null && ClientPlayNetworking.canSend(ImageUploadChunkPayload.TYPE);
	}

	public static void reportScreenshotCanceled() {
		showMessage("Screenshot sharing canceled.");
	}

	public static void reportImageCanceled() {
		showMessage("Image sharing canceled.");
	}

	private static void showMessage(String message) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.execute(() -> {
			minecraft.gui.hud.getChat().addClientSystemMessage(Component.literal(message));
		});
	}
}