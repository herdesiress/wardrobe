package island.wardrobe.mixin;

import island.wardrobe.CountryFlags;
import island.wardrobe.SharedLooks;
import island.wardrobe.IslandConveniences;
import island.wardrobe.IslandTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerTabOverlay.class)
abstract class IslandTabFlags {
    @ModifyConstant(method = "render", constant = @Constant(intValue = 13))
    private int wardrobeWiderPingCell(int width) {
        return wardrobeNumericPing() ? width + 17 : width;
    }

    @Inject(method = "renderPingIcon", at = @At("HEAD"), cancellable = true)
    private void wardrobeCountryFlag(GuiGraphics graphics, int width, int x, int y, PlayerInfo player,
                                     CallbackInfo callback) {
        String flag = SharedLooks.country(player.getProfile().id());
        if (!wardrobeNumericPing()) {
            if (CountryFlags.draw(graphics, flag, x + width - 11, y + 1)) callback.cancel();
            return;
        }
        int latency = player.getLatency();
        String ping = latency < 0 ? "—" : latency >= 1000 ? "999+" : Integer.toString(latency);
        var font = Minecraft.getInstance().font;
        int right = x + width - 1;
        CountryFlags.draw(graphics, flag, right - 27, y + 1);
        graphics.drawString(font, ping, right - font.width(ping), y, 0xFFE4E4E4);
        callback.cancel();
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean wardrobeNumericPing() {
        return IslandConveniences.enabled(IslandConveniences.Feature.TAB_PING)
                && IslandTools.isIsland(Minecraft.getInstance());
    }
}
