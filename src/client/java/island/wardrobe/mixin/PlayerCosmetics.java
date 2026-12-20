package island.wardrobe.mixin;

import island.wardrobe.BackRenderState;
import island.wardrobe.PlacedItem;

import island.wardrobe.Wardrobe;
import island.wardrobe.LocalLookContext;
import island.wardrobe.SharedLooks;
import net.minecraft.network.chat.Component;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
abstract class PlayerCosmetics {
    @Shadow @Final protected ItemModelResolver itemModelResolver;
    @Shadow protected EntityModel<?> model;

    @Unique private static final double WARDROBE_MOUNT_LIFT = 1.65;
    @Unique private static final double WARDROBE_MOUNT_REAR = 0.18;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("RETURN"))
    private void extractCosmetics(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo callback) {
        if (entity instanceof net.minecraft.world.entity.decoration.ArmorStand
                && Wardrobe.replacesAttached(entity, entity.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD))) {
            state.wornHeadType = null;
            state.wornHeadProfile = null;
            state.headItem.clear();
        }
        if (!(state instanceof BackRenderState backState)) return;
        var back = backState.wardrobeBack();
        if (back != null) back.clear();
        var client = Minecraft.getInstance();
        boolean local = entity == client.player;
        if (local ? !Wardrobe.active || !LocalLookContext.viewingSelf(client) : !SharedLooks.visible(entity)) return;
        if (!local && state.nameTag != null) {
            state.nameTag = state.nameTag.copy().append(Component.literal("  [Local look]").withColor(0xAFCDEC));
        }
        boolean crouching = state.hasPose(net.minecraft.world.entity.Pose.CROUCHING);
        var stack = local ? (crouching ? Wardrobe.crouchingBack : Wardrobe.back)
                : SharedLooks.stack(entity, "back", crouching);
        if (!stack.isEmpty()) {
            itemModelResolver.updateForLiving(backState.wardrobeCreateBack(), stack, ItemDisplayContext.HEAD, entity);
            backState.wardrobeBackPlacement(local ? Wardrobe.placement(Wardrobe.modelFor("back"))
                    : SharedLooks.placement(entity, "back"));
        }
        var hat = local ? (crouching ? Wardrobe.crouchingHat : Wardrobe.hat)
                : SharedLooks.stack(entity, "hat", crouching);
        if (hat.isEmpty()) return;
        var original = entity.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        if (!original.isEmpty() && !Wardrobe.cosmeticSlot(original).equals("hat")) return;
        state.wornHeadType = null;
        state.wornHeadProfile = null;
        itemModelResolver.updateForLiving(state.headItem, hat, ItemDisplayContext.HEAD, entity);
        PlacedItem.apply(state.headItem, local ? Wardrobe.placement(Wardrobe.modelFor("hat"))
                : SharedLooks.placement(entity, "hat"));
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"))
    private void submitCosmetics(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                 CameraRenderState camera, CallbackInfo callback) {
        if (state.isInvisibleToPlayer || !(state instanceof BackRenderState backState)
                || !(model instanceof PlayerModel playerModel)) return;
        var wardrobeBack = backState.wardrobeBack();
        if (wardrobeBack == null || wardrobeBack.isEmpty()) return;
        pose.pushPose();
        playerModel.root().translateAndRotate(pose);
        var placement = backState.wardrobeBackPlacement();
        pose.translate(placement.side(), playerModel.head.y / 16.0 - placement.height(),
                WARDROBE_MOUNT_REAR + placement.depth());
        pose.scale(placement.scale(), placement.scale(), placement.scale());
        pose.translate(0, -WARDROBE_MOUNT_LIFT, 0);
        CustomHeadLayer.translateToHead(pose, CustomHeadLayer.Transforms.DEFAULT);
        wardrobeBack.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }
}
