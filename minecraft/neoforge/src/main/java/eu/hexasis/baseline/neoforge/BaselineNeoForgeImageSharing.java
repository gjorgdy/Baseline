package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.client.BaselineImageUploadProcessor;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Path;

public final class BaselineNeoForgeImageSharing {
	private BaselineNeoForgeImageSharing() {
	}

	public static boolean shareScreenshot(Path screenshot, String caption) {
		if (Minecraft.getInstance().getConnection() == null) {
			showMessage("Your screenshot could not be shared: you are not connected to a server.");
			return false;
		}
		boolean queued = BaselineImageUploadProcessor.submitScreenshot(
				screenshot, caption, chunk -> PacketDistributor.sendToServer(new ImageUploadChunkPayload(chunk)),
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
		if (Minecraft.getInstance().getConnection() == null) {
			showMessage("Your clipboard image could not be shared: you are not connected to a server.");
			return false;
		}
		boolean queued = BaselineImageUploadProcessor.submitClipboardImage(
				caption, chunk -> PacketDistributor.sendToServer(new ImageUploadChunkPayload(chunk)),
				failure -> showMessage("Your clipboard image could not be shared: " + failure.getMessage()));
		if (!queued) {
			showMessage("Your clipboard image could not be shared: the image upload queue is full.");
		}
		return queued;
	}

	public static void reportScreenshotCanceled() {
		showMessage("Screenshot sharing canceled.");
	}

	private static void showMessage(String message) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.execute(() -> minecraft.gui.getChat().addMessage(Component.literal(message)));
	}
}