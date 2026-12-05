package eu.hexasis.baseline.fabric.mixin.client;

import eu.hexasis.baseline.client.image.ScreenshotShareState;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.File;

@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
	@Inject(method = "getFile(Ljava/io/File;)Ljava/io/File;", at = @At("RETURN"), remap = false)
	private static void baseline$trackLatestScreenshot(File screenshotDirectory,
			CallbackInfoReturnable<File> callback) {
		ScreenshotShareState.setLatestScreenshot(callback.getReturnValue().toPath());
	}
}