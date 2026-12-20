package island.wardrobe.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import island.wardrobe.IslandConveniences;
import island.wardrobe.LocalLookContext;
import island.wardrobe.PlacedItem;
import island.wardrobe.Wardrobe;
import island.wardrobe.SharedLooks;
import island.wardrobe.WeaponSkinRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemModelResolver.class)
abstract class ItemModels {
    @WrapMethod(method = "appendItemLayers")
    private void wardrobeRender(ItemStackRenderState renderState, ItemStack stack,
                                ItemDisplayContext context, Level level, ItemOwner owner, int seed,
                                Operation<Void> original) {
        if (context == ItemDisplayContext.GUI) {
            wardrobeGuiItem(renderState, stack, context, level, owner, seed, original);
            return;
        }
        if (owner == null || (!Wardrobe.active && !SharedLooks.hasPeers())) {
            original.call(renderState, stack, context, level, owner, seed);
            return;
        }
        var player = owner.asLivingEntity();
        var client = Minecraft.getInstance();
        boolean local = player != null && player == client.player;
        if (player == null || (local ? !Wardrobe.active || !LocalLookContext.viewingSelf(client)
                : !SharedLooks.visible(player))) {
            original.call(renderState, stack, context, level, owner, seed);
            return;
        }

        boolean rightHand;
        switch (context) {
            case FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_RIGHT_HAND -> rightHand = true;
            case FIRST_PERSON_LEFT_HAND, THIRD_PERSON_LEFT_HAND -> rightHand = false;
            default -> {
                original.call(renderState, stack, context, level, owner, seed);
                return;
            }
        }
        if (local && (stack == Wardrobe.accessory || stack == Wardrobe.crouchingAccessory)) {
            PlacedItem.apply(renderState, Wardrobe.placement(Wardrobe.modelFor("accessory")));
            original.call(renderState, stack, context, level, owner, seed);
            return;
        }

        if (WeaponSkinRender.isPreviewStack(stack)) {
            original.call(renderState, stack, context, level, owner, seed);
            return;
        }

        boolean mainHand = rightHand == (player.getMainArm() == HumanoidArm.RIGHT);
        var held = local ? LocalLookContext.carriedByHand(client.player, mainHand)
                : mainHand ? player.getMainHandItem() : player.getOffhandItem();
        var slot = Wardrobe.weapon(held);
        var skin = local ? Wardrobe.modelFor(slot) : SharedLooks.model(player, slot);
        if (skin == null || (held != stack && (!local || !ItemStack.isSameItemSameComponents(held, stack)))) {
            original.call(renderState, stack, context, level, owner, seed);
            return;
        }
        var visual = WeaponSkinRender.visual(held, skin,
                local ? Wardrobe.chroma(skin) : SharedLooks.chroma(player, slot));
        PlacedItem.apply(renderState, local ? Wardrobe.placement(skin) : SharedLooks.placement(player, slot));
        if (player.getUseItem() == held) {
            WeaponSkinRender.render(player, held, visual,
                    () -> original.call(renderState, visual, context, level, owner, seed));
        } else {
            original.call(renderState, visual, context, level, owner, seed);
        }
    }

    @Unique
    private static void wardrobeGuiItem(ItemStackRenderState renderState, ItemStack stack,
                                        ItemDisplayContext context, Level level, ItemOwner owner, int seed,
                                        Operation<Void> original) {
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player != null && owner != null && owner.asLivingEntity() == player) {
            var steady = IslandConveniences.steadyHotbarIcon(client, stack);
            if (steady != stack) {
                original.call(renderState, steady, context, level, owner, seed);
                return;
            }
        }
        if (!Wardrobe.active || player == null || player.isSpectator() || WeaponSkinRender.isPreviewStack(stack)
                || (owner != null && owner.asLivingEntity() != player)) {
            original.call(renderState, stack, context, level, owner, seed);
            return;
        }
        var slot = Wardrobe.weapon(stack);
        var skin = Wardrobe.modelFor(slot);
        if (skin == null || (!LocalLookContext.renderingInventoryStack(stack)
                && !LocalLookContext.ownsInventoryStack(player, stack))) {
            original.call(renderState, stack, context, level, owner, seed);
            return;
        }
        var visual = WeaponSkinRender.visual(stack, skin, Wardrobe.chroma(skin));
        if (player.getUseItem() == stack) {
            WeaponSkinRender.render(player, stack, visual,
                    () -> original.call(renderState, visual, context, level, owner, seed));
        } else {
            original.call(renderState, visual, context, level, owner, seed);
        }
        LocalLookContext.guiSkinSubmitted(stack, slot);
    }
}
