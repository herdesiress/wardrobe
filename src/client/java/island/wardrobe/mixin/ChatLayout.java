package island.wardrobe.mixin;

import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChatComponent.class)
interface ChatLayout {
    @Accessor("allMessages")
    List<GuiMessage> wardrobeMessages();

    @Accessor("trimmedMessages")
    List<GuiMessage.Line> wardrobeLines();

    @Accessor("chatScrollbarPos")
    int wardrobeScroll();

    @Invoker("isChatHidden")
    boolean wardrobeChatHidden();

    @Invoker("getWidth")
    int wardrobeChatWidth();

    @Invoker("getScale")
    double wardrobeChatScale();

    @Invoker("getLineHeight")
    int wardrobeChatLineHeight();
}
