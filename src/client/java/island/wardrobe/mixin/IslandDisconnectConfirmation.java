package island.wardrobe.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import island.wardrobe.IslandConveniences;
import island.wardrobe.IslandTools;
import island.wardrobe.hud.IslandHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PauseScreen.class)
abstract class IslandDisconnectConfirmation {
    @WrapOperation(method = "method_19836", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/chat/report/ReportingContext;draftReportHandled(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/screens/Screen;Ljava/lang/Runnable;Z)V"))
    private void wardrobeConfirmDisconnect(ReportingContext reporting, Minecraft client, Screen parent,
                                           Runnable disconnect, boolean quitting, Operation<Void> original, Button clicked) {
        if (!IslandConveniences.enabled(IslandConveniences.Feature.CONFIRM_DISCONNECT)
                || !IslandTools.isIsland(client) || !IslandHud.inIslandGame()) {
            original.call(reporting, client, parent, disconnect, quitting);
            return;
        }
        client.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                original.call(reporting, client, parent, disconnect, quitting);
            } else {
                clicked.active = true;
                client.setScreen(parent);
            }
        }, Component.literal("Leave this Island match?"), Component.literal("Disconnecting will take you out of MCC Island."),
                Component.literal("Disconnect"), Component.literal("Keep playing")));
    }
}
