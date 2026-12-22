package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.brigadier.suggestion.Suggestion;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.ImagePreviews;
import eu.hexasis.baseline.shared.chat.EmojiMenuSuggestion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
abstract class EmojiSuggestionListMixin {
	@Unique
	private static final int baseline$maxTextures = 64;
	@Unique
	private static final int baseline$rowHeight = 12;
	@Unique
	private static final int baseline$iconSize = 10;
	@Unique
	private static final Map<String, List<ResourceLocation>> baseline$textures =
			new LinkedHashMap<>(16, 0.75f, true);
	@Unique
	private static final Set<String> baseline$failedTextures = new HashSet<>();
	@Unique
	private static final System.Logger baseline$logger =
			System.getLogger(EmojiSuggestionListMixin.class.getName());
	@Shadow
	@Final
	private Rect2i rect;
	@Shadow
	@Final
	private List<Suggestion> suggestionList;
	@Shadow
	private int offset;
	@Shadow
	public abstract void select(int index);
	@Shadow
	public abstract void useSuggestion();
	@Unique
	private static int baseline$textureCount;

	@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;II)V", at = @At("TAIL"))
	private void baseline$renderEmojiSuggestions(
			GuiGraphics graphics, int mouseX, int mouseY, CallbackInfo callback) {
		Minecraft minecraft = Minecraft.getInstance();
		int visibleRows = Math.min(suggestionList.size() - offset, rect.getHeight() / baseline$rowHeight);
		for (int row = 0; row < visibleRows; row++) {
			Suggestion suggestion = suggestionList.get(offset + row);
			if (!(suggestion instanceof EmojiMenuSuggestion emojiSuggestion) || emojiSuggestion.imageUrl() == null) {
				continue;
			}
			ImagePreview preview = ImagePreviews.findUrl(emojiSuggestion.imageUrl());
			if (preview == null) {
				continue;
			}
			List<ResourceLocation> textures = baseline$textures(minecraft, preview);
			if (textures == null || textures.isEmpty()) {
				continue;
			}
			int frame = preview.currentFrameIndex(System.currentTimeMillis());
			ResourceLocation texture = textures.get(Math.min(frame, textures.size() - 1));
			graphics.blit(texture, rect.getX() + 2, rect.getY() + row * baseline$rowHeight + 1,
					baseline$iconSize, baseline$iconSize, 0, 0,
					preview.width(), preview.height(), preview.width(), preview.height());
		}
	}

	@Inject(method = "mouseClicked(III)Z", at = @At("HEAD"), cancellable = true)
	private void baseline$insertEmojiOnIconClick(
			int mouseX, int mouseY, int mouseButton, CallbackInfoReturnable<Boolean> callback) {
		if (mouseButton != 0 || !rect.contains(mouseX, mouseY)
				|| mouseX < rect.getX() + 2 || mouseX >= rect.getX() + 2 + baseline$iconSize) {
			return;
		}
		int row = (mouseY - rect.getY()) / baseline$rowHeight;
		int suggestionIndex = offset + row;
		if (row >= rect.getHeight() / baseline$rowHeight || suggestionIndex >= suggestionList.size()
				|| !(suggestionList.get(suggestionIndex) instanceof EmojiMenuSuggestion)) {
			return;
		}
		select(suggestionIndex);
		useSuggestion();
		callback.setReturnValue(true);
	}

	@Unique
	private static List<ResourceLocation> baseline$textures(Minecraft minecraft, ImagePreview preview) {
		if (baseline$failedTextures.contains(preview.url())) {
			return null;
		}
		List<ResourceLocation> textures = baseline$textures.get(preview.url());
		if (textures == null) {
			List<ResourceLocation> created = new ArrayList<>(preview.frameCount());
			String baseName = UUID.nameUUIDFromBytes(preview.url().getBytes(StandardCharsets.UTF_8))
					.toString().replace("-", "");
			try {
				for (int index = 0; index < preview.frameCount(); index++) {
					NativeImage image = NativeImage.read(new ByteArrayInputStream(preview.framePngBytes(index)));
					ResourceLocation identifier = ResourceLocation.fromNamespaceAndPath(
							"baseline", "emoji_suggestions/" + baseName + "_" + index);
					minecraft.getTextureManager().register(identifier, new DynamicTexture(image));
					created.add(identifier);
				}
				textures = List.copyOf(created);
				baseline$textures.put(preview.url(), textures);
				baseline$textureCount += textures.size();
				while (baseline$textureCount > baseline$maxTextures && !baseline$textures.isEmpty()) {
					String oldestUrl = baseline$textures.keySet().iterator().next();
					List<ResourceLocation> oldestTextures = baseline$textures.remove(oldestUrl);
					baseline$textureCount -= oldestTextures.size();
					oldestTextures.forEach(minecraft.getTextureManager()::release);
				}
			} catch (IOException | RuntimeException exception) {
				created.forEach(minecraft.getTextureManager()::release);
				baseline$failedTextures.add(preview.url());
				baseline$logger.log(System.Logger.Level.WARNING,
						"Could not decode a Discord emoji suggestion image.", exception);
				return null;
			}
		}
		return textures;
	}
}