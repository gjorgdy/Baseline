package eu.hexasis.baseline.fabric;

import eu.hexasis.baseline.client.BaselineImageUploadProcessor;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;

public final class BaselineFabricImageSharing {
	private BaselineFabricImageSharing() {
	}

	public static boolean shareScreenshot(Path screenshot, String caption) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!canSendImage(minecraft)) {
			showMessage("Your screenshot could not be shared: the connected server does not support image uploads.");
			return false;
		}
		boolean queued = BaselineImageUploadProcessor.submitScreenshot(
				screenshot, caption, chunk -> ClientPlayNetworking.send(new ImageUploadChunkPayload(chunk)),
				failure -> showMessage("Your screenshot could not be shared: " + failure.getMessage()));
		if (!queued) {
			showMessage("Your screenshot could not be shared: the image upload queue is full.");
		}
		return queued;
	}

	public static boolean handleClipboardPaste(String caption) {
		if (!BaselineImageUploadProcessor.clipboardContainsImage()) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (!canSendImage(minecraft)) {
			showMessage("Your clipboard image could not be shared: the connected server does not support image uploads.");
			return false;
		}
		boolean queued = BaselineImageUploadProcessor.submitClipboardImage(
				caption, chunk -> ClientPlayNetworking.send(new ImageUploadChunkPayload(chunk)),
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

	private static void showMessage(String message) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.execute(() -> {
			minecraft.gui.hud.getChat().addClientSystemMessage(Component.literal(message));
		});
	}
}