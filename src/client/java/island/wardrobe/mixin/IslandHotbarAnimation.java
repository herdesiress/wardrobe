package island.wardrobe.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import island.wardrobe.IslandConveniences;
import island.wardrobe.IslandTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Gui.class)
abstract class IslandHotbarAnimation {
    @WrapOperation(method = "renderSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;getPopTime()I"))
    private int wardrobeHotbarPopTime(ItemStack stack, Operation<Integer> original) {
        if (IslandConveniences.enabled(IslandConveniences.Feature.REDUCE_HOTBAR_MOTION)
                && IslandTools.isIsland(Minecraft.getInstance())) return 0;
        return original.call(stack);
    }
}
