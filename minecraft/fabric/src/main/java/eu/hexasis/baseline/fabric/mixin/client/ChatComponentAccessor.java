package eu.hexasis.baseline.fabric.mixin.client;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessage.Line;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
	@Accessor(value = "allMessages", remap = false)
	List<GuiMessage> baseline$getAllMessages();

	@Accessor(value = "trimmedMessages", remap = false)
	List<Line> baseline$getTrimmedMessages();

	@Accessor(value = "chatScrollbarPos", remap = false)
	int baseline$getChatScrollbarPos();

	@Accessor(value = "chatScrollbarPos", remap = false)
	void baseline$setChatScrollbarPos(int position);

	@Invoker(value = "refreshTrimmedMessages", remap = false)
	void baseline$refreshTrimmedMessages();
}
