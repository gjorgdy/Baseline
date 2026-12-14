package eu.hexasis.baseline.fabric.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.MediaPreviewHitboxes;
import eu.hexasis.baseline.client.chat.MentionCompletionState;
import eu.hexasis.baseline.client.connection.MentionSuggestionsReceiver;
import eu.hexasis.baseline.client.image.UploadProcessor;
import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.fabric.ImageSharing;
import eu.hexasis.baseline.fabric.MentionQueryPayload;
import eu.hexasis.baseline.fabric.MediaViewerScreen;
import eu.hexasis.baseline.fabric.ScreenshotShareScreen;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Shadow(remap = false) protected EditBox input;
	@Shadow(remap = false) private CommandSuggestions commandSuggestions;
	@Unique private MentionCompletionState baseline$mentionState;
	@Unique private boolean baseline$nativeMentionSuggestionsVisible;

	@Inject(method = "init", at = @At("TAIL"), remap = false)
	private void baseline$registerMentionSuggestionHandler(CallbackInfo callback) {
		baseline$mentionState().clear();
		MentionSuggestionsReceiver.setHandler(suggestions -> {
			baseline$refreshMentionState();
			if (baseline$mentionState().accept(suggestions, input.getValue(), input.getCursorPosition(),
					baseline$canSendMentionQueries())) {
				baseline$showNativeMentionSuggestions();
			}
		});
	}

	@Inject(method = "removed", at = @At("HEAD"), remap = false)
	private void baseline$clearMentionSuggestions(CallbackInfo callback) {
		baseline$hideNativeMentionSuggestions();
		baseline$mentionState().clear();
		MentionSuggestionsReceiver.setHandler(ignored -> { });
	}

	@Inject(method = "onEdited(Ljava/lang/String;)V", at = @At("TAIL"), remap = false)
	private void baseline$trackMentionInput(String value, CallbackInfo callback) {
		baseline$refreshMentionState();
		baseline$showNativeMentionSuggestions();
	}

	@Inject(method = "keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z", at = @At("HEAD"),
			cancellable = true, remap = false)
	private void baseline$pasteClipboardImage(KeyEvent event, CallbackInfoReturnable<Boolean> callback) {
		baseline$refreshMentionState();
		if (!event.isPaste()
				|| !UploadProcessor.clipboardContainsImage()) {
			return;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		ImageSharing.openClipboardImageShare(
				(ChatScreen) (Object) this, caption, () -> input.setValue(""));
		callback.setReturnValue(true);
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
			at = @At("TAIL"), remap = false)
	private void baseline$updateMentionSuggestions(
			GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo callback) {
		baseline$refreshMentionState();
	}

	@Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
			at = @At("HEAD"), cancellable = true, remap = false)
	private void baseline$openMediaViewer(MouseButtonEvent event, boolean doubleClick,
			CallbackInfoReturnable<Boolean> callback) {
		baseline$refreshMentionState();
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return;
		}
		String url = MediaPreviewHitboxes.findUrl(event.x(), event.y());
		if (url != null) {
			ConfirmLinkScreen.confirmLinkNow((ChatScreen) (Object) this, URI.create(url), false);
			callback.setReturnValue(true);
			return;
		}
		ImagePreview preview = MediaPreviewHitboxes.find(event.x(), event.y());
		if (preview != null) {
			Minecraft.getInstance().gui.setScreen(new MediaViewerScreen((ChatScreen) (Object) this, preview));
			callback.setReturnValue(true);
		}
	}

	@Inject(method = "handleComponentClicked(Lnet/minecraft/network/chat/Style;Z)Z",
			at = @At("HEAD"), cancellable = true, remap = false)
	private void baseline$openScreenshotShareLink(Style style, boolean includeInsertion,
			CallbackInfoReturnable<Boolean> callback) {
		if (!(style.getClickEvent() instanceof ClickEvent.OpenUrl openUrl)) {
			return;
		}
		URI uri = openUrl.uri();
		if (!"baseline".equals(uri.getScheme()) || !"share".equals(uri.getHost())) {
			return;
		}
		String token = uri.getPath();
		Path screenshot = token == null ? null : ScreenshotShareState.screenshotForShareToken(
				token.startsWith("/") ? token.substring(1) : token);
		if (screenshot != null) {
			String caption = input.getValue().isBlank() ? null : input.getValue();
			Minecraft.getInstance().gui.setScreen(new ScreenshotShareScreen(
					(ChatScreen) (Object) this, screenshot, caption, () -> input.setValue("")));
		}
		callback.setReturnValue(true);
	}

	@Unique
	private MentionCompletionState baseline$mentionState() {
		if (baseline$mentionState == null) {
			baseline$mentionState = new MentionCompletionState();
		}
		return baseline$mentionState;
	}

	@Unique
	private boolean baseline$canSendMentionQueries() {
		return Minecraft.getInstance().getConnection() != null
				&& ClientPlayNetworking.canSend(MentionQueryPayload.TYPE);
	}

	@Unique
	private void baseline$refreshMentionState() {
		MentionCompletionState state = baseline$mentionState();
		boolean serverSupportsQueries = baseline$canSendMentionQueries();
		BaselineMentionQuery query = state.update(input.getValue(), input.getCursorPosition(),
				System.currentTimeMillis(), serverSupportsQueries);
		if (!state.isVisible()) {
			baseline$hideNativeMentionSuggestions();
		}
		if (query != null) {
			ClientPlayNetworking.send(new MentionQueryPayload(query.requestId(), query.prefix()));
		}
	}

	@Unique
	private void baseline$showNativeMentionSuggestions() {
		MentionCompletionState state = baseline$mentionState();
		if (!state.isVisible()) {
			return;
		}
		baseline$hideNativeMentionSuggestions();
		StringRange range = StringRange.between(state.tokenStart(), state.tokenEnd());
		List<Suggestion> suggestions = state.suggestions().stream()
				.map(suggestion -> new Suggestion(range, "@" + suggestion.displayName()))
				.toList();
		Suggestions nativeSuggestions = new Suggestions(range, suggestions);
		((CommandSuggestionsAccessor) (Object) commandSuggestions).baseline$setPendingSuggestions(
				CompletableFuture.completedFuture(nativeSuggestions));
		commandSuggestions.showSuggestions(true);
		baseline$nativeMentionSuggestionsVisible = commandSuggestions.isVisible();
	}

	@Unique
	private void baseline$hideNativeMentionSuggestions() {
		if (baseline$nativeMentionSuggestionsVisible) {
			commandSuggestions.hide();
			baseline$nativeMentionSuggestionsVisible = false;
		}
	}
}