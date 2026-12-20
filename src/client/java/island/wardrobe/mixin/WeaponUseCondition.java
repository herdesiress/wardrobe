package island.wardrobe.mixin;

import island.wardrobe.WeaponSkinRender;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.IsUsingItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(IsUsingItem.class)
abstract class WeaponUseCondition {
    @Redirect(method = "get", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getUseItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack wardrobeUsingStack(LivingEntity entity, ItemStack stack, ClientLevel level,
                                        LivingEntity owner, int seed, ItemDisplayContext context) {
        return WeaponSkinRender.useItemFor(entity, stack);
    }
}
