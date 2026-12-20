package island.wardrobe.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import island.wardrobe.LocalLookContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Gui.class)
abstract class HotbarWeaponSkins {
    @WrapOperation(method = "renderSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;III)V"))
    private void wardrobeRenderHotbarItem(GuiGraphics graphics, LivingEntity owner, ItemStack stack,
                                         int x, int y, int seed, Operation<Void> original) {
        if (owner != Minecraft.getInstance().player) {
            original.call(graphics, owner, stack, x, y, seed);
            return;
        }
        LocalLookContext.renderInventoryStack(LocalLookContext.Surface.HOTBAR, stack, () -> original.call(graphics, owner, stack, x, y, seed));
    }
}
