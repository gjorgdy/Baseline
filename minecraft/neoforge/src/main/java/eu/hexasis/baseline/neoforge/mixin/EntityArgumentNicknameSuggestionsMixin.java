package eu.hexasis.baseline.neoforge.mixin;

import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.arguments.selector.EntitySelectorParser;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;

@Mixin(EntitySelectorParser.class)
abstract class EntityArgumentNicknameSuggestionsMixin {
	@Inject(method = "fillSuggestions", at = @At("RETURN"), cancellable = true, remap = false)
	private <S> void baseline$quoteNamesWithSpaces(
			SuggestionsBuilder builder,
			java.util.function.Consumer<SuggestionsBuilder> consumer,
			CallbackInfoReturnable<CompletableFuture<Suggestions>> callback) {
		callback.setReturnValue(callback.getReturnValue().thenApply(suggestions -> {
			ArrayList<Suggestion> quoted = new ArrayList<>(suggestions.getList().size());
			boolean changed = false;
			for (Suggestion suggestion : suggestions.getList()) {
				String text = suggestion.getText();
				if (text.chars().anyMatch(Character::isWhitespace)
						&& !(text.startsWith("\"") && text.endsWith("\""))) {
					text = "\"" + text + "\"";
					changed = true;
					quoted.add(new Suggestion(suggestion.getRange(), text, suggestion.getTooltip()));
				} else {
					quoted.add(suggestion);
				}
			}
			return changed ? new Suggestions(suggestions.getRange(), quoted) : suggestions;
		}));
	}
}
