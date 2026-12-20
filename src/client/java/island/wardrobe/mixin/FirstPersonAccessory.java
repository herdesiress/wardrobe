package island.wardrobe.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import island.wardrobe.Wardrobe;
import island.wardrobe.LocalLookContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ItemInHandRenderer.class)
abstract class FirstPersonAccessory {
    @ModifyVariable(method = "renderArmWithItem", at = @At("HEAD"), argsOnly = true)
    private ItemStack wardrobeAccessory(ItemStack original, AbstractClientPlayer player, float partialTick,
                                        float pitch, InteractionHand hand, float swing, ItemStack stack,
                                        float equip, PoseStack pose, SubmitNodeCollector collector, int light) {
        var client = Minecraft.getInstance();
        if (Wardrobe.active && hand == InteractionHand.OFF_HAND && player == client.player
                && LocalLookContext.viewingSelf(client) && original == LocalLookContext.carriedByHand(client.player, false)
                && Wardrobe.canReplaceAccessory(original)) {
            var accessory = player.isCrouching() ? Wardrobe.crouchingAccessory : Wardrobe.accessory;
            if (!accessory.isEmpty()) return accessory;
        }
        return original;
    }
}
