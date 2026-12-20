package island.wardrobe;

import net.minecraft.client.renderer.item.ItemStackRenderState;

public interface BackRenderState {
    ItemStackRenderState wardrobeBack();
    ItemStackRenderState wardrobeCreateBack();
    CosmeticPlacement wardrobeBackPlacement();
    void wardrobeBackPlacement(CosmeticPlacement placement);
}
