package island.wardrobe.mixin;

import island.wardrobe.WeaponSkinRender;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.UseDuration;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(UseDuration.class)
abstract class WeaponUseDuration {
    @Redirect(method = "get", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getUseItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack wardrobeUsingStack(LivingEntity entity, ItemStack stack, ClientLevel level,
                                        ItemOwner owner, int seed) {
        return WeaponSkinRender.useItemFor(entity, stack);
    }
}
