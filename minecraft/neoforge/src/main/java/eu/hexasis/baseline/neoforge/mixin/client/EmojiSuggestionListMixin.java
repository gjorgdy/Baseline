package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.brigadier.suggestion.Suggestion;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.ImagePreviews;
import eu.hexasis.baseline.neoforge.EmojiTextureRenderer;
import eu.hexasis.baseline.shared.chat.EmojiMenuSuggestion;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
abstract class EmojiSuggestionListMixin {
	@Unique
	private static final int baseline$rowHeight = 12;
	@Unique
	private static final int baseline$iconSize = 10;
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

	@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;II)V", at = @At("TAIL"))
	private void baseline$renderEmojiSuggestions(
			GuiGraphics graphics, int mouseX, int mouseY, CallbackInfo callback) {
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
			EmojiTextureRenderer.render(graphics, preview,
					rect.getX() + 2, rect.getY() + row * baseline$rowHeight + 1,
					baseline$iconSize, baseline$iconSize);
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
}