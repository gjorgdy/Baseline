package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.CompletableFuture;

@Mixin(CommandSuggestions.class)
interface CommandSuggestionsAccessor {
	@Accessor("pendingSuggestions")
	void baseline$setPendingSuggestions(CompletableFuture<Suggestions> suggestions);
}