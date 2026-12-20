package island.wardrobe.mixin;

import island.wardrobe.BackRenderState;
import island.wardrobe.CosmeticPlacement;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
abstract class PlayerBackState implements BackRenderState {
    @Unique private ItemStackRenderState wardrobeBack;
    @Unique private CosmeticPlacement wardrobePlacement = CosmeticPlacement.DEFAULT;

    @Override
    public CosmeticPlacement wardrobeBackPlacement() {
        return wardrobePlacement;
    }

    @Override
    public void wardrobeBackPlacement(CosmeticPlacement placement) {
        wardrobePlacement = placement;
    }

    @Override
    public ItemStackRenderState wardrobeBack() {
        return wardrobeBack;
    }

    @Override
    public ItemStackRenderState wardrobeCreateBack() {
        if (wardrobeBack == null) wardrobeBack = new ItemStackRenderState();
        return wardrobeBack;
    }
}
