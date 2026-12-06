package eu.hexasis.baseline.neoforge.mixin.client;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessage.Line;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
	@Accessor("allMessages")
	List<GuiMessage> baseline$getAllMessages();

	@Accessor("trimmedMessages")
	List<Line> baseline$getTrimmedMessages();

	@Accessor("chatScrollbarPos")
	int baseline$getChatScrollbarPos();

	@Accessor("chatScrollbarPos")
	void baseline$setChatScrollbarPos(int position);

	@Invoker("refreshTrimmedMessages")
	void baseline$refreshTrimmedMessages();
}
