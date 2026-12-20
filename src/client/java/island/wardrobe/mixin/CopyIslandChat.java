package island.wardrobe.mixin;

import island.wardrobe.IslandTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
abstract class CopyIslandChat {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void copyIslandMessage(MouseButtonEvent event, boolean doubleClick,
                                   CallbackInfoReturnable<Boolean> callback) {
        if (event.button() != GLFW.GLFW_MOUSE_BUTTON_RIGHT
                || (event.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) == 0) return;
        var client = Minecraft.getInstance();
        if (!IslandTools.isIsland(client)) return;
        var chat = client.gui.getChat();
        var layout = (ChatLayout) chat;
        if (layout.wardrobeChatHidden()) return;

        double scale = layout.wardrobeChatScale();
        double x = event.x() / scale - 4;
        double y = Math.floor((client.getWindow().getGuiScaledHeight() - 40) / scale) - event.y() / scale;
        if (x < -2 || x > Math.ceil(layout.wardrobeChatWidth() / scale) || y <= 0) return;
        int row = (int) Math.ceil(y / layout.wardrobeChatLineHeight()) - 1;
        int line = row + layout.wardrobeScroll();
        var lines = layout.wardrobeLines();
        if (row >= chat.getLinesPerPage() || line < 0 || line >= lines.size()) return;

        int message = -1;
        for (int i = 0; i <= line; i++) {
            if (lines.get(i).endOfEntry()) message++;
        }
        var messages = layout.wardrobeMessages();
        if (message < 0 || message >= messages.size()) return;
        String text = messages.get(message).content().getString();
        if (text.isBlank()) return;
        client.keyboardHandler.setClipboard(text);
        client.gui.setOverlayMessage(Component.literal("Chat message copied"), false);
        callback.setReturnValue(true);
    }
}
