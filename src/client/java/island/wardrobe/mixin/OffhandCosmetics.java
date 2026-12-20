package island.wardrobe.mixin;

import island.wardrobe.Wardrobe;
import island.wardrobe.LocalLookContext;
import island.wardrobe.SharedLooks;
import island.wardrobe.PlacedItem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ArmedEntityRenderState.class)
abstract class OffhandCosmetics {
    @Inject(method = "extractArmedEntityRenderState", at = @At("RETURN"))
    private static void extractAccessory(LivingEntity entity, ArmedEntityRenderState state,
                                         ItemModelResolver resolver, float delta, CallbackInfo callback) {
        if (entity instanceof net.minecraft.world.entity.decoration.ArmorStand) {
            boolean rightHanded = state.mainArm == HumanoidArm.RIGHT;
            if (Wardrobe.replacesAttached(entity, entity.getMainHandItem())) {
                (rightHanded ? state.rightHandItemState : state.leftHandItemState).clear();
            }
            if (Wardrobe.replacesAttached(entity, entity.getOffhandItem())) {
                (rightHanded ? state.leftHandItemState : state.rightHandItemState).clear();
            }
        }
        var client = Minecraft.getInstance();
        boolean local = entity == client.player;
        if ((local ? !Wardrobe.active || !LocalLookContext.viewingSelf(client) : !SharedLooks.visible(entity))
                || !Wardrobe.canReplaceAccessory(entity.getOffhandItem())) return;
        var accessory = local ? (entity.isCrouching() ? Wardrobe.crouchingAccessory : Wardrobe.accessory)
                : SharedLooks.stack(entity, "accessory", entity.isCrouching());
        if (accessory.isEmpty()) return;
        var placement = local ? Wardrobe.placement(Wardrobe.modelFor("accessory"))
                : SharedLooks.placement(entity, "accessory");
        if (state.mainArm == HumanoidArm.RIGHT) {
            resolver.updateForLiving(state.leftHandItemState, accessory,
                    ItemDisplayContext.THIRD_PERSON_LEFT_HAND, entity);
            PlacedItem.apply(state.leftHandItemState, placement);
        } else {
            resolver.updateForLiving(state.rightHandItemState, accessory,
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, entity);
            PlacedItem.apply(state.rightHandItemState, placement);
        }
    }
}
