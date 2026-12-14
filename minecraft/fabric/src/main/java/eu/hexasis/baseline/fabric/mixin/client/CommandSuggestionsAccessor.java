package eu.hexasis.baseline.fabric.mixin.client;

import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.CompletableFuture;

@Mixin(CommandSuggestions.class)
interface CommandSuggestionsAccessor {
	@Accessor(value = "pendingSuggestions", remap = false)
	void baseline$setPendingSuggestions(CompletableFuture<Suggestions> suggestions);
}