package island.wardrobe.mixin;

import island.wardrobe.IslandActivity;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class IslandActivityPackets {
    @Inject(method = "setTitleText", at = @At("TAIL"))
    private void wardrobeResult(ClientboundSetTitleTextPacket packet, CallbackInfo callback) {
        IslandActivity.title(packet.text());
    }

    @Inject(method = "setSubtitleText", at = @At("TAIL"))
    private void wardrobeSplit(ClientboundSetSubtitleTextPacket packet, CallbackInfo callback) {
        IslandActivity.subtitle(packet.text());
    }

    @Inject(method = "handleSoundEvent", at = @At("TAIL"))
    private void wardrobeDojoSound(ClientboundSoundPacket packet, CallbackInfo callback) {
        IslandActivity.sound(packet.getSound().value().location());
    }
}
