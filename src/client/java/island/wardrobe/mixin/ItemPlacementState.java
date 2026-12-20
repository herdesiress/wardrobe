package island.wardrobe.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import island.wardrobe.CosmeticPlacement;
import island.wardrobe.PlacedItem;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStackRenderState.class)
abstract class ItemPlacementState implements PlacedItem {
    @Unique private CosmeticPlacement wardrobePlacement = CosmeticPlacement.DEFAULT;

    @Override
    public void wardrobePlace(CosmeticPlacement placement) {
        wardrobePlacement = placement;
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void clearPlacement(CallbackInfo callback) {
        wardrobePlacement = CosmeticPlacement.DEFAULT;
    }

    @WrapMethod(method = "submit")
    private void submitWithPlacement(PoseStack pose, SubmitNodeCollector collector, int light,
                                     int overlay, int outline, Operation<Void> original) {
        var placement = wardrobePlacement;
        if (placement.equals(CosmeticPlacement.DEFAULT)) {
            original.call(pose, collector, light, overlay, outline);
            return;
        }
        pose.pushPose();
        try {
            pose.translate(placement.side(), placement.height(), placement.depth());
            pose.scale(placement.scale(), placement.scale(), placement.scale());
            original.call(pose, collector, light, overlay, outline);
        } finally {
            pose.popPose();
        }
    }
}
