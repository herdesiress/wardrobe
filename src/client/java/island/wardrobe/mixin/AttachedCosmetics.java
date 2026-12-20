package island.wardrobe.mixin;

import island.wardrobe.Wardrobe;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ItemModelResolver.class)
abstract class AttachedCosmetics {
    @ModifyVariable(method = "updateForNonLiving", at = @At("HEAD"), argsOnly = true)
    private ItemStack suppressReplacedCosmetic(ItemStack original, ItemStackRenderState state, ItemStack input,
                                               ItemDisplayContext context, Entity entity) {
        return entity instanceof Display.ItemDisplay && Wardrobe.replacesAttached(entity, original)
                ? ItemStack.EMPTY : original;
    }
}
