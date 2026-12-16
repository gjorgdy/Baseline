package eu.hexasis.baseline.fabric.mixin.client;

import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.CompletableFuture;

/** Exposes the pending command-suggestion future for Baseline's client completion flow. */
@Mixin(CommandSuggestions.class)
interface CommandSuggestionsAccessor {
	/**
	 * Replaces the pending suggestions future used by the target command-suggestion screen.
	 *
	 * @param suggestions future containing suggestions to display
	 */
	@Accessor(value = "pendingSuggestions", remap = false)
	void baseline$setPendingSuggestions(CompletableFuture<Suggestions> suggestions);
}