package eu.hexasis.baseline.neoforge.mixin.client;

import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EditBox.class)
interface EditBoxAccessor {
	@Accessor("displayPos")
	int baseline$getDisplayPos();
}