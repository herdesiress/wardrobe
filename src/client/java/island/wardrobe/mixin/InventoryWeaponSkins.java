package island.wardrobe.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import island.wardrobe.LocalLookContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractContainerScreen.class)
abstract class InventoryWeaponSkins {
    @WrapOperation(method = "renderSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;renderItem(Lnet/minecraft/world/item/ItemStack;III)V"))
    private void wardrobeRenderInventoryItem(GuiGraphics graphics, ItemStack stack, int x, int y, int seed,
                                            Operation<Void> original, GuiGraphics slotGraphics, Slot slot) {
        var player = Minecraft.getInstance().player;
        if (player == null || slot.container != player.getInventory()) {
            original.call(graphics, stack, x, y, seed);
            return;
        }
        LocalLookContext.renderInventoryStack(LocalLookContext.Surface.INVENTORY, stack, () -> original.call(graphics, stack, x, y, seed));
    }
}
